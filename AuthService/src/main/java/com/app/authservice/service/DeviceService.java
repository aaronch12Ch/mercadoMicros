package com.app.authservice.service;

import com.app.authservice.dto.Responses;
import com.app.authservice.exception.ApiException;
import com.app.authservice.model.Account;
import com.app.authservice.model.Role;
import com.app.authservice.repository.DeviceRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los clientes usan su cuenta en dos teléfonos como máximo. El personal sigue entrando siempre con código. */
@Service
public class DeviceService {

    private static final Logger log = LoggerFactory.getLogger(DeviceService.class);
    static final int limit = 2;
    private static final Duration trust = Duration.ofDays(30);

    private final DeviceRepository devices;
    private final SessionService sessions;
    private final Clock clock;

    DeviceService(DeviceRepository devices, SessionService sessions, Clock clock) {
        this.devices = devices;
        this.sessions = sessions;
        this.clock = clock;
    }

    /**
     * @param account cuenta.
     * @return true si tiene límite de teléfonos (solo clientes).
     */
    static boolean limited(Account account) {
        return account.roles().stream().allMatch(role -> role == Role.CLIENT);
    }

    /**
     * Abre la sesión sin código si el teléfono se confirmó en los últimos 30 días.
     * @param account cuenta.
     * @param token llave del teléfono.
     * @param deviceId identificador del aparato.
     * @return la sesión, si el teléfono es de confianza.
     */
    @Transactional
    public Optional<Responses.Session> openOnKnown(Account account, String token, String deviceId) {
        if (token == null || !limited(account)) {
            return Optional.empty();
        }
        devices.deleteOutdated(account.id(), account.accountVersion());
        var now = clock.instant();
        return devices.find(account.id(), Passwords.fingerprint(token))
                .filter(device -> device.verifiedAt().plus(trust).isAfter(now))
                .map(device -> {
                    var sessionId = UUID.randomUUID().toString();
                    devices.used(device.id(), sessionId, device.verifiedAt(), now);
                    return sessions.open(account, sessionId, deviceId);
                });
    }

    /**
     * Los teléfonos que hay que mostrar para quitar uno; vacío si este puede entrar.
     * @param account cuenta.
     * @param token llave del teléfono.
     * @param replace teléfono que se quiere quitar, o null.
     * @return los teléfonos registrados, o vacío.
     */
    @Transactional
    public List<Responses.Device> blocking(Account account, String token, Long replace) {
        if (!limited(account)) {
            return List.of();
        }
        devices.deleteOutdated(account.id(), account.accountVersion());
        var found = devices.of(account.id());
        boolean known = token != null
                && found.stream().anyMatch(device -> device.tokenHash().equals(Passwords.fingerprint(token)));
        boolean replacing = replace != null && found.stream().anyMatch(device -> device.id() == replace);
        if (known || replacing || found.size() < limit) {
            return List.of();
        }
        return found.stream().map(device -> view(device, null)).toList();
    }

    /**
     * Tras confirmar el código: guarda el teléfono y devuelve la llave con la que se le reconoce.
     * @param account cuenta.
     * @param token llave que ya tenía, o null.
     * @param replace teléfono que se quita, o null.
     * @param name nombre del equipo.
     * @param sessionId sesión que se abre.
     * @return la llave de este teléfono.
     */
    @Transactional
    public String register(Account account, String token, Long replace, String name, String sessionId) {
        devices.lockAccount(account.id());
        var now = clock.instant();
        if (token != null) {
            var known = devices.find(account.id(), Passwords.fingerprint(token));
            if (known.isPresent()) {
                devices.used(known.get().id(), sessionId, now, now);
                return token;
            }
        }
        var found = devices.of(account.id());
        if (found.size() >= limit) {
            var old = found.stream().filter(device -> replace != null && device.id() == replace).findFirst()
                    .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "Vuelve a iniciar sesión."));
            forget(account.id(), old);
        }
        var created = Passwords.randomToken();
        devices.add(account.id(), Passwords.fingerprint(created), name, account.accountVersion(), sessionId, now);
        return created;
    }

    /**
     * @param userId usuario.
     * @param currentSession sesión desde la que se pregunta.
     * @return sus teléfonos, marcando el actual.
     */
    @Transactional
    public List<Responses.Device> list(long userId, String currentSession) {
        return devices.of(userId).stream().map(device -> view(device, currentSession)).toList();
    }

    /**
     * Quita un teléfono del usuario.
     * @param userId usuario.
     * @param deviceId teléfono.
     */
    @Transactional
    public void remove(long userId, long deviceId) {
        var device = devices.of(userId).stream().filter(found -> found.id() == deviceId).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Ese teléfono ya no está."));
        forget(userId, device);
    }

    /**
     * Quitar un teléfono también cierra lo que tenga abierto.
     * @param userId usuario.
     * @param device teléfono que se borra.
     */
    private void forget(long userId, DeviceRepository.Device device) {
        devices.delete(device.id());
        sessions.close(device.sessionId());
        log.info("event=device_removed userId={} deviceId={}", userId, device.id());
    }

    /**
     * @param device teléfono guardado.
     * @param currentSession sesión actual.
     * @return cómo se le muestra a la persona.
     */
    private static Responses.Device view(DeviceRepository.Device device, String currentSession) {
        return new Responses.Device(device.id(), device.name(), device.lastUsedAt(),
                device.sessionId().equals(currentSession));
    }
}
