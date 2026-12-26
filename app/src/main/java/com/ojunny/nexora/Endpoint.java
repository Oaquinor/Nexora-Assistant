package com.ojunny.nexora;

import java.net.URI;
import java.util.Locale;

/** A configured HTTPS base origin. Never follows arbitrary model-supplied URLs. */
final class Endpoint {
    static URI parse(String raw) {
        URI u = URI.create(raw.trim());
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null
                || u.getUserInfo() != null || u.getQuery() != null || u.getFragment() != null
                || u.getPort() == 0 || u.getPort() > 65535) {
            throw new IllegalArgumentException("Usa una dirección HTTPS válida, sin usuario, contraseña ni parámetros.");
        }
        String p = u.getPath();
        if (p != null && !p.isEmpty() && !p.equals("/")) {
            throw new IllegalArgumentException("Introduce solo el origen HTTPS, sin rutas.");
        }
        return URI.create("https://" + u.getRawAuthority().toLowerCase(Locale.ROOT));
    }
    static String model(String raw) {
        String m = raw.trim();
        if (!m.matches("[A-Za-z0-9_.:/-]{1,100}")) throw new IllegalArgumentException("Identificador de modelo inválido.");
        return m;
    }
}
