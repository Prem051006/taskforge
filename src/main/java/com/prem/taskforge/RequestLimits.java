package com.prem.taskforge;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
class RequestLimits implements WebMvcConfigurer, HandlerInterceptor {
    private final Window jobs = new Window(120);

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/jobs", "/jobs/**", "/api/jobs", "/api/jobs/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        return jobs.allow(req.getUserPrincipal().getName(), Clock.systemUTC().instant().getEpochSecond(), res);
    }

    static class Window {
        private final Map<String,Integer> counts = new HashMap<>();
        private final int limit;
        private long minute;

        Window(int limit) { this.limit = limit; }

        synchronized boolean allow(String key, long seconds, HttpServletResponse response) {
            if (minute != seconds / 60) {
                counts.clear();
                minute = seconds / 60;
            }
            int used = counts.getOrDefault(key, 0);
            if (used >= limit || (used == 0 && counts.size() >= 50000)) {
                response.setHeader("Retry-After", Long.toString(60 - seconds % 60));
                response.setStatus(429);
                return false;
            }
            counts.put(key, used + 1);
            return true;
        }
    }
}
