package br.com.bomgas.bina;

import java.net.URI;
import java.net.URISyntaxException;

/** Immutable destination: the application only ever uses the one fixed at build time. */
public final class EnvironmentConfig {
    private final String baseUrl;
    private final String channel;
    private final String label;

    private EnvironmentConfig(String baseUrl, String channel, String label) {
        this.baseUrl = baseUrl;
        this.channel = channel;
        this.label = label;
    }

    /** Server and update channel of this flavor; no preference or screen can replace them. */
    public static EnvironmentConfig active() {
        return fixed(BuildConfig.SERVER_URL, BuildConfig.UPDATE_CHANNEL);
    }

    static EnvironmentConfig fixed(String url, String channel) {
        String base = url;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return new EnvironmentConfig(base, channel, channel.equals("prod") ? "Produção" : "DEV");
    }

    /** Test seam for loopback servers; application code must only use {@link #active()}. */
    static EnvironmentConfig local(String address, String portText) {
        String host = address == null ? "" : address.trim();
        int port;
        try {
            if (portText == null || !portText.trim().matches("[0-9]{1,5}")) throw new NumberFormatException();
            port = Integer.parseInt(portText.trim());
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Informe uma porta entre 1 e 65535");
        }
        String scheme = "http";
        if (host.startsWith("http://") || host.startsWith("https://")) {
            int separator = host.indexOf("://");
            scheme = host.substring(0, separator);
            host = host.substring(separator + 3);
        }
        try {
            URI uri = new URI(scheme + "://" + host + ":" + port);
            if (host.isEmpty() || uri.getHost() == null || uri.getUserInfo() != null
                    || !uri.getRawPath().isEmpty() || uri.getQuery() != null || uri.getFragment() != null
                    || uri.getPort() != port) throw new URISyntaxException(host, "host inválido");
            // A port belongs in its own field; colons are only accepted in bracketed IPv6.
            if (host.contains(":") && !(host.startsWith("[") && host.endsWith("]")))
                throw new URISyntaxException(host, "porta duplicada");
            return new EnvironmentConfig(uri.toASCIIString(), "dev", "Local · " + uri.toASCIIString());
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Informe um endereço válido, sem caminho ou porta");
        }
    }

    public String baseUrl() { return baseUrl; }
    public String channel() { return channel; }
    public String eventsUrl() { return baseUrl + "/api/eventos"; }
    public String sourcesUrl() { return baseUrl + "/api/origens"; }
    public String label() { return label; }
}
