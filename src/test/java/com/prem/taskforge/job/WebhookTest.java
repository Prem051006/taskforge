package com.prem.taskforge.job;

import com.prem.taskforge.PostgresTest;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import okhttp3.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.*;

@PostgresTest
@org.springframework.security.test.context.support.WithMockUser
class WebhookTest {
    @Autowired JobRepository jobs;
    @Autowired JobClaimService service;

    @Test
    void notificationProvidersUseFixedDestinations() {
        List<Request> sent = new ArrayList<>();
        WebhookClient client = new WebhookClient("") {
            @Override Response execute(Request request) {
                sent.add(request);
                return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(200).message("test").body(ResponseBody.create("",MediaType.get("text/plain"))).build();
            }
        };
        client.notifyOwner = "alice";
        client.bot = "123:example";
        client.chat = "12345";
        client.emailKey = "example";
        client.from = "sender@example.com";
        client.to = "recipient@example.com";
        Job job = new Job();
        job.setName("Daily reminder");
        job.configure(null,Job.Channel.TELEGRAM);
        assertFalse(client.send(job).success());
        job.assignTo("alice");
        assertTrue(client.send(job).success());
        job.configure(null,Job.Channel.EMAIL);
        assertTrue(client.send(job).success());
        assertEquals("api.telegram.org", sent.get(0).url().host());
        assertEquals("api.resend.com", sent.get(1).url().host());
    }

    @Test
    void restrictsDestinations() throws Exception {
        WebhookClient client = new WebhookClient("hooks.example.com");
        assertTrue(client.accepts("https://hooks.example.com/events"));
        for (String url : List.of("http://hooks.example.com", "https://localhost",
                "https://hooks.example.com.evil.example", "https://user@hooks.example.com",
                "https://hooks.example.com:8443", "https://127.0.0.1")) {
            assertFalse(client.accepts(url));
        }
        for (String ip : List.of("::1", "0.0.0.0", "127.0.0.1", "10.1.1.1", "172.16.1.1",
                "192.168.0.1", "169.254.169.254", "100.64.0.1", "224.0.0.1")) {
            assertFalse(WebhookClient.publicIpv4(InetAddress.getByName(ip)));
        }
        assertTrue(WebhookClient.publicIpv4(InetAddress.getByName("8.8.8.8")));
    }

    @Test
    void workerRetriesWithStableKeyAndReportsLatestOutcome() {
        jobs.deleteAll();
        List<String> keys = new ArrayList<>();
        WebhookClient client = new WebhookClient("hooks.example.com") {
            @Override
            Response execute(Request request) throws SocketTimeoutException {
                assertEquals("POST", request.method());
                keys.add(request.header("Idempotency-Key"));
                if (keys.size() == 1) throw new SocketTimeoutException();
                return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(keys.size() == 2 ? 503 : 204).message("test")
                        .body(ResponseBody.create("", MediaType.get("text/plain"))).build();
            }
        };
        JobController controller = new JobController(jobs, client);
        Long id = controller.create(new JobController.CreateJobRequest(
                "demo", null, null, null, "https://hooks.example.com/events", null, null)).id();
        JobWorker worker = new JobWorker(service, client);
        worker.poll();
        assertEquals("Delivery timed out", controller.get(id).lastResult());
        worker.poll();
        assertEquals("HTTP 503", controller.get(id).lastResult());
        worker.poll();
        var result = controller.get(id);
        assertEquals(JobStatus.SUCCEEDED, result.status());
        assertEquals(2, result.attempts());
        assertEquals("HTTP 204", result.lastResult());
        assertNotNull(result.lastAttemptAt());
        assertEquals(java.util.Collections.nCopies(3, "taskforge-" + id), keys);
    }
}
