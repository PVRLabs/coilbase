package pvrlabs.coilbase.jex.pac4j;

import io.avaje.jex.http.Context;
import io.avaje.jex.http.HttpResponseException;
import io.avaje.jex.http.HttpStatus;
import org.pac4j.core.context.Cookie;
import org.pac4j.core.context.WebContext;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

record JexContext(Context request, URI origin, Map<String, String[]> parameters) implements WebContext {
    JexContext(Context request, URI origin) {
        this(request, origin, Map.of());
    }

    static JexContext withForm(Context request, URI origin) {
        String contentType = request.contentType();
        if (contentType == null || !"application/x-www-form-urlencoded".equalsIgnoreCase(
                contentType.split(";", 2)[0].trim())) {
            return new JexContext(request, origin);
        }

        // Jex 3.7's form parser requires an exact Content-Type header.
        var fields = new HashMap<String, List<String>>();
        try {
            for (String field : request.body().split("&")) {
                if (field.isEmpty()) {
                    continue;
                }
                String[] pair = field.split("=", 2);
                String name = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
                String value = pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
                fields.computeIfAbsent(name, key -> new ArrayList<>()).add(value);
            }
        } catch (IllegalArgumentException malformedForm) {
            throw new HttpResponseException(HttpStatus.BAD_REQUEST_400);
        }
        var parameters = new HashMap<String, String[]>();
        fields.forEach((name, values) -> parameters.put(name, values.toArray(String[]::new)));
        return new JexContext(request, origin, parameters);
    }

    public Map<String, String[]> getRequestParameters() { return parameters; }

    public Optional<String> getRequestParameter(String name) {
        var values = getRequestParameters().get(name);
        return values != null && values.length == 1 ? Optional.of(values[0]) : Optional.empty();
    }
    public Optional<Object> getRequestAttribute(String name) { return Optional.ofNullable(request.attribute(name)); }
    public void setRequestAttribute(String name, Object value) { request.attribute(name, value); }
    public Optional<String> getRequestHeader(String name) {
        var values = request.headerValues(name);
        return values != null && values.size() == 1 ? Optional.of(values.getFirst()) : Optional.empty();
    }
    public String getRequestMethod() { return request.method(); }
    public String getRemoteAddr() { return request.ip(); }
    public void setResponseHeader(String name, String value) { request.header(name, value); }
    public Optional<String> getResponseHeader(String name) { return Optional.ofNullable(request.responseHeader(name)); }
    public void setResponseContentType(String value) { request.contentType(value); }
    public String getServerName() { return origin.getHost(); }
    public int getServerPort() { return origin.getPort() != -1 ? origin.getPort() : isSecure() ? 443 : 80; }
    public String getScheme() { return origin.getScheme(); }
    public boolean isSecure() { return "https".equals(getScheme()); }
    public String getFullRequestURL() { return origin + request.path(); }
    public String getPath() { return request.path(); }
    public Collection<Cookie> getRequestCookies() {
        return request.cookieMap().entrySet().stream().map(e -> new Cookie(e.getKey(), e.getValue())).toList();
    }
    public void addResponseCookie(Cookie cookie) {
        throw new UnsupportedOperationException("This integration manages the browser session cookie");
    }
}
