package com.app.authservice.service;

import com.app.authservice.exception.ApiException;
import com.app.authservice.repository.TemporaryStore;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Límite de contraseñas fallidas, por correo más IP y por IP. */
@Component
public class Attempts {

    private static final Duration window = Duration.ofMinutes(15);
    private static final int maxPerEmail = 3;
    private static final int maxPerAddress = 10;

    private final TemporaryStore store;

    Attempts(TemporaryStore store) {
        this.store = store;
    }

    /**
     * Se cuenta antes de comprobar para que las peticiones en paralelo no se salten el límite.
     * @param email correo.
     * @param address IP.
     * @return el intento contado; lanza error si ya se pasó del límite.
     */
    Attempt start(String email, String address) {
        var emailKey = emailKey(email, address);
        var addressKey = "fail:address:" + address;
        return new Attempt(emailKey, count(emailKey, maxPerEmail), addressKey, count(addressKey, maxPerAddress));
    }

    /**
     * Descuenta un intento que salió bien.
     * @param attempt intento.
     */
    void succeeded(Attempt attempt) {
        store.decrement(attempt.emailKey());
        store.decrement(attempt.addressKey());
    }

    /**
     * Si se llegó al máximo, empieza el bloqueo.
     * @param attempt intento.
     */
    void failed(Attempt attempt) {
        if (attempt.byEmail() >= maxPerEmail) {
            store.expire(attempt.emailKey(), window);
        }
        if (attempt.byAddress() >= maxPerAddress) {
            store.expire(attempt.addressKey(), window);
        }
    }

    /**
     * Borra los fallos de ese correo desde esa IP.
     * @param email correo.
     * @param address IP.
     */
    void reset(String email, String address) {
        store.delete(emailKey(email, address));
    }

    /**
     * Desbloquear cambia la clave de la cuenta, así que sus contadores anteriores dejan de contar.
     * @param email cuenta que se desbloquea.
     */
    void unlock(String email) {
        store.put("unlock:" + email, Passwords.randomToken(), window);
    }

    /**
     * @param key contador.
     * @param limit máximo.
     * @return cuántos van; lanza error 429 si se pasa.
     */
    private long count(String key, int limit) {
        long count = store.increment(key, window);
        if (count > limit) {
            store.decrement(key);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Demasiados intentos. Espera unos minutos.",
                    store.timeToLive(key));
        }
        return count;
    }

    /**
     * @param email correo.
     * @param address IP.
     * @return la clave del contador de esa pareja.
     */
    private String emailKey(String email, String address) {
        return "fail:email:" + email + "|" + store.get("unlock:" + email).orElse("") + "|" + address;
    }

    record Attempt(String emailKey, long byEmail, String addressKey, long byAddress) {
    }
}
