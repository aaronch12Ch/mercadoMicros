package com.app.authservice.config;

import com.app.authservice.model.Role;
import com.app.authservice.repository.AccountRepository;
import com.app.authservice.service.Passwords;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrap implements ApplicationRunner {

    private final AppProperties properties;
    private final AccountRepository accounts;
    private final PasswordEncoder encoder;

    AdminBootstrap(AppProperties properties, AccountRepository accounts, PasswordEncoder encoder) {
        this.properties = properties;
        this.accounts = accounts;
        this.encoder = encoder;
    }

    /**
     * Al arrancar, crea la cuenta del administrador principal si no existe.
     * @param args argumentos de arranque.
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var email = Passwords.normalizeEmail(properties.adminEmail());
        if (accounts.findByEmail(email).isPresent()) {
            return;
        }
        Passwords.check(properties.adminInitialPassword());
        var hash = encoder.encode(properties.adminInitialPassword());
        accounts.create("Administrador", email, null, hash, true, Role.ADMIN);
    }
}
