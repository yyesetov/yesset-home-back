package yessethome.kz.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Security headers on every response and a 64 KB cap on request bodies (photos have their own limit). */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class HttpHygieneFilter extends OncePerRequestFilter {

    public static final int MAX_JSON_BODY = 64 * 1024;

    private final boolean hsts;

    public HttpHygieneFilter(YessetProperties props) {
        this.hsts = props.hsts();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "same-origin");
        if (hsts) response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");

        boolean photoUpload = "POST".equals(request.getMethod()) && request.getRequestURI().endsWith("/api/v1/photos");
        if (!photoUpload) {
            if (request.getContentLengthLong() > MAX_JSON_BODY) {
                response.setStatus(413);
                response.setContentType("application/problem+json");
                response.setCharacterEncoding("UTF-8");
                response.getOutputStream().write("""
                        {"type":"about:blank","title":"Payload too large","status":413,"code":"payload_too_large","detail":"Запрос слишком большой."}"""
                        .getBytes(StandardCharsets.UTF_8));
                return;
            }
            request = new LimitedRequest(request, MAX_JSON_BODY);
        }
        chain.doFilter(request, response);
    }

    /** Guards chunked bodies that have no Content-Length: reading stops with an error past the limit. */
    static final class LimitedRequest extends HttpServletRequestWrapper {
        private final long limit;
        private ServletInputStream stream;

        LimitedRequest(HttpServletRequest request, long limit) {
            super(request);
            this.limit = limit;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (stream == null) stream = new LimitedStream(super.getInputStream(), limit);
            return stream;
        }
    }

    static final class LimitedStream extends ServletInputStream {
        private final ServletInputStream in;
        private final long limit;
        private long read;

        LimitedStream(ServletInputStream in, long limit) {
            this.in = in;
            this.limit = limit;
        }

        private void count(long n) throws IOException {
            if (n > 0 && (read += n) > limit) throw new IOException("Request body too large");
        }

        @Override public int read() throws IOException { int b = in.read(); if (b >= 0) count(1); return b; }
        @Override public int read(byte[] b, int off, int len) throws IOException { int n = in.read(b, off, len); count(n); return n; }
        @Override public boolean isFinished() { return in.isFinished(); }
        @Override public boolean isReady() { return in.isReady(); }
        @Override public void setReadListener(ReadListener l) { in.setReadListener(l); }
        @Override public void close() throws IOException { in.close(); }
    }
}
