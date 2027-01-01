package com.prem.taskforge.job;

import com.microsoft.playwright.*;
import com.prem.taskforge.PostgresTest;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import static org.junit.jupiter.api.Assertions.*;

// Opt in with mvnw -Dtest=DashboardIT test on a machine with Chrome installed.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "taskforge.worker.enabled=true"})
@Import({PostgresTest.Database.class, DashboardIT.Receiver.class})
class DashboardIT {
    @Value("${local.server.port}") int port;
    @Autowired Receiver receiver;

    @TestConfiguration(proxyBeanMethods = false)
    static class Receiver {
        final LinkedBlockingQueue<String> deliveries = new LinkedBlockingQueue<>();

        @Bean(destroyMethod = "stop")
        LocalEndpoint endpoint() throws IOException {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/events", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                deliveries.add(exchange.getRequestMethod() + " " +
                        exchange.getRequestHeaders().getFirst("Idempotency-Key") + " " + body);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
            });
            server.start();
            return new LocalEndpoint(server);
        }

        @Bean @Primary
        WebhookClient testDelivery(LocalEndpoint local) {
            return new WebhookClient("receiver.example.com") {
                @Override
                Response execute(Request request) throws IOException {
                    // Only this test replaces the final transport, never the production DNS policy.
                    String url = "http://127.0.0.1:" + local.server().getAddress().getPort() + "/events";
                    return new OkHttpClient().newCall(request.newBuilder().url(url).build()).execute();
                }
            };
        }
    }

    record LocalEndpoint(HttpServer server) {
        public void stop() { server.stop(0); }
    }

    @Test
    void dashboardToReceiver() throws Exception {
        try (Playwright engine = Playwright.create();
             Browser browser = engine.chromium().launch(new BrowserType.LaunchOptions().setChannel("chrome"))) {
            Page page = browser.newPage();
            page.onPageError(System.err::println);
            page.onResponse(r -> {
                if (r.status() >= 400) System.err.println(r.status() + " " + r.url());
            });
            page.setDefaultTimeout(15000);
            page.navigate("http://127.0.0.1:" + port);
            page.click("#switch");
            page.fill("[name=username]", "browser_test");
            page.fill("[name=password]", "temporary-test-only");
            page.click("#enter");
            page.click("#create");
            page.fill("#name", "Delivery check");
            page.fill("#url", "https://receiver.example.com/events");
            page.click("#save");
            page.waitForSelector("text=Delivery check");
            assertEquals("POST taskforge-1 {\"jobId\":1}", receiver.deliveries.poll(15, TimeUnit.SECONDS));
            page.waitForSelector("text=HTTP 204");
            page.click("#ask");
            page.fill("#prompt","Which jobs succeeded?");
            page.click("#question button");
            page.waitForSelector("#chat >> text=Delivery check");
            page.fill("#prompt","Remind me to study CDS tomorrow at 6 am");
            page.click("#question button");
            page.click("text=Review draft");
            assertEquals("study CDS",page.inputValue("#name"));
            assertTrue(page.inputValue("#runAt").endsWith("T06:00"));
            assertEquals(1,page.locator("#rows tr").count());
            page.click("#close");
            page.click("#create");
            page.fill("#name", "Weekly report");
            page.selectOption("#cadence","WEEKLY");
            page.fill("#runAt","2035-05-20T12:00");
            page.click("#save");
            page.waitForSelector("text=↻ weekly");
            page.screenshot(new Page.ScreenshotOptions().setPath(java.nio.file.Path.of("target/dashboard.png")));
            page.setViewportSize(390,844);
            page.click("text=History");
            page.waitForSelector("text=1 successful out of 1 recent attempts");
            page.click("#hideRuns");
            page.setViewportSize(1280,800);
            page.onDialog(dialog -> dialog.accept());
            page.click("#manage");
            page.click("#generate");
            page.waitForSelector("#secret");
            assertTrue(page.inputValue("#secret").startsWith("tf_"));
            page.click("#revoke");
            page.waitForSelector("text=Key revoked.");
            page.click("#dismiss");
            page.click("#logout");
            page.waitForSelector("#credentials");
            page.fill("[name=username]", "browser_test");
            page.fill("[name=password]", "temporary-test-only");
            page.click("#enter");
            page.waitForSelector("text=Delivery check");
        }
    }
}
