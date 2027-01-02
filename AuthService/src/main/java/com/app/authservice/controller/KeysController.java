package com.app.authservice.controller;

import com.app.authservice.security.TokenService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class KeysController {

    private final TokenService tokens;

    KeysController(TokenService tokens) {
        this.tokens = tokens;
    }

    /** @return la llave pública con la que los demás servicios verifican los tokens. */
    @GetMapping("/.well-known/jwks.json")
    Map<String, Object> publicKeys() {
        return tokens.publicKeys();
    }
}
