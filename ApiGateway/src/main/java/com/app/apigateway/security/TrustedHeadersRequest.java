package com.app.apigateway.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;

/** Sustituye las cabeceras internas para que el visitante no pueda inventarlas. */
public class TrustedHeadersRequest extends HttpServletRequestWrapper {

    private final Map<String, String> own = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    public TrustedHeadersRequest(HttpServletRequest request, String address, String secret, String correlationId) {
        super(request);
        own.put("X-Client-Ip", address);
        own.put("X-Gateway-Secret", secret);
        own.put("X-Correlation-Id", correlationId);
    }

    @Override
    public String getHeader(String name) {
        var value = own.get(name);
        return value != null ? value : super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        var value = own.get(name);
        return value != null ? Collections.enumeration(Collections.singletonList(value)) : super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
        var names = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        Collections.list(super.getHeaderNames()).forEach(name -> names.put(name, name));
        own.keySet().forEach(name -> names.put(name, name));
        return Collections.enumeration(names.values());
    }
}
