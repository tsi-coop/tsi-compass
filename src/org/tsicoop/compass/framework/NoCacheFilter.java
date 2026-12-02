package org.tsicoop.compass.framework;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * Forces every static page/script/style to revalidate with the server on each
 * request instead of being served straight from the browser's disk cache.
 * Jetty's DefaultServlet already sends Last-Modified and honors conditional
 * GETs (If-Modified-Since -> 304), but with no explicit Cache-Control header
 * browsers apply heuristic freshness and can keep serving a page from a
 * previous release for minutes to hours after a new WAR is deployed - the
 * "team sees old screens after a release" symptom this filter exists to kill.
 *
 * "no-cache" (not "no-store") is deliberate: the browser still keeps a local
 * copy and may reuse it, but only after the server confirms via the
 * conditional GET above that it's still current - so a repeat visit costs a
 * cheap round trip (usually a 304), not a full re-download.
 */
public class NoCacheFilter implements Filter {

    @Override
    public void init(FilterConfig filterConfig) {}

    @Override
    public void destroy() {}

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (response instanceof HttpServletResponse) {
            ((HttpServletResponse) response).setHeader("Cache-Control", "no-cache, must-revalidate");
        }
        chain.doFilter(request, response);
    }
}
