package com.prem.taskforge.job;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.*;
import java.time.Duration;
import java.util.*;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WebhookClient {
    record Result(boolean success, String message) {}
    private final List<String> hosts;
    private final OkHttpClient client;

    public WebhookClient(@Value("${taskforge.webhook.hosts:}") String approvedHosts) {
        hosts = Arrays.stream(approvedHosts.split(",")).map(String::strip)
                .map(s -> s.toLowerCase(Locale.ROOT)).toList();
        client = new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .dns(WebhookClient::resolve)
                .followRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(Duration.ofSeconds(3))
                .callTimeout(Duration.ofSeconds(10))
                .build();
    }

    boolean accepts(String url) {
        if (url == null || url.length() > 2048 || url.contains("\\")) return false;
        HttpUrl target = HttpUrl.parse(url);
        if (target == null || !target.isHttps() || target.port() != 443
                || !target.username().isEmpty() || !target.password().isEmpty()
                || target.fragment() != null) return false;
        String host = target.host();
        return hosts.contains(host) && host.matches("[a-z0-9.-]+[.][a-z]{2,}")
                && !host.endsWith(".localhost") && !host.endsWith(".local");
    }

    // Validate the actual addresses used by the socket. No second DNS lookup.
    static List<InetAddress> resolve(String host) throws UnknownHostException {
        List<InetAddress> addresses = Dns.SYSTEM.lookup(host).stream()
                .filter(Inet4Address.class::isInstance).toList();
        if (addresses.isEmpty() || addresses.stream().anyMatch(address -> !publicIpv4(address))) {
            throw new UnknownHostException("Destination blocked");
        }
        return addresses;
    }

    static boolean publicIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address) || address.isSiteLocalAddress()
                || address.isLoopbackAddress() || address.isLinkLocalAddress()) return false;
        byte[] ip = address.getAddress();
        int a = ip[0] & 255, b = ip[1] & 255, c = ip[2] & 255;
        return a != 0 && a < 224
                && !(a == 100 && b >= 64 && b <= 127)
                && !(a == 192 && (b == 0 || b == 88 && c == 99))
                && !(a == 198 && (b == 18 || b == 19 || b == 51 && c == 100))
                && !(a == 203 && b == 0 && c == 113)
                && !address.getHostAddress().equals("168.63.129.16");
    }

    Result send(Job job) {
        if (!accepts(job.getUrl())) return new Result(false, "Destination blocked");
        Request request = new Request.Builder().url(job.getUrl())
                .header("Idempotency-Key", "taskforge-" + job.getId())
                .post(RequestBody.create("{\"jobId\":" + job.getId() + "}",
                        MediaType.get("application/json"))).build();
        try (Response response = execute(request)) {
            return new Result(response.isSuccessful(), "HTTP " + response.code());
        } catch (InterruptedIOException e) {
            return new Result(false, "Delivery timed out");
        } catch (UnknownHostException e) {
            return new Result(false, "Destination blocked or unavailable");
        } catch (IOException e) {
            return new Result(false, "Delivery failed");
        }
    }

    Response execute(Request request) throws IOException {
        return client.newCall(request).execute();
    }
}
