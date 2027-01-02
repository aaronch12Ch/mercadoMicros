package com.app.apigateway.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Map;
import java.util.TreeMap;

/** Sustituye las cabeceras internas para que el visitante no pueda inventarlas. */
public class TrustedHeadersRequest extends HttpServletRequestWrapper {

    private static final String webSecretHeader = "X-Web-Secret";

    private final Map<String, String> own = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    /**
     * @param request petición original.
     * @param address IP del visitante.
     * @param secret secreto de ApiGateway.
     * @param correlationId identificador para seguir la petición.
     */
    public TrustedHeadersRequest(HttpServletRequest request, String address, String secret, String correlationId) {
        super(request);
        own.put("X-Client-Ip", address);
        own.put("X-Gateway-Secret", secret);
        own.put("X-Correlation-Id", correlationId);
    }

    /**
     * @param name cabecera.
     * @return el valor propio si es interna; el secreto de la web nunca se entrega.
     */
    @Override
    public String getHeader(String name) {
        if (webSecretHeader.equalsIgnoreCase(name)) {
            return null;
        }
        var value = own.get(name);
        return value != null ? value : super.getHeader(name);
    }

    /**
     * @param name cabecera.
     * @return sus valores, con la misma regla.
     */
    @Override
    public Enumeration<String> getHeaders(String name) {
        if (webSecretHeader.equalsIgnoreCase(name)) {
            return Collections.emptyEnumeration();
        }
        var value = own.get(name);
        return value != null ? Collections.enumeration(Collections.singletonList(value)) : super.getHeaders(name);
    }

    /** @return las cabeceras que verá el servicio. */
    @Override
    public Enumeration<String> getHeaderNames() {
        var names = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        Collections.list(super.getHeaderNames()).forEach(name -> names.put(name, name));
        own.keySet().forEach(name -> names.put(name, name));
        names.remove(webSecretHeader);
        return Collections.enumeration(names.values());
    }
}
