package cloudinfraautitoragent;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ApprovalServiceTest {

    /** A clock the test can move forward. */
    static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-25T10:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private Path logFile;

    private ApprovalService service() throws IOException {
        logFile = Files.createTempFile("audit", ".log");
        return new ApprovalService(clock, Duration.ofMinutes(2), new AuditLog(logFile, clock));
    }

    @Test
    void validTokenWorksOnce() throws IOException {
        var svc = service();
        String token = svc.grant("b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        assertTrue(svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION).allowed());
        assertFalse(svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION).allowed(), "second use must be refused");
    }

    @Test
    void unknownOrMissingTokenIsRefused() throws IOException {
        var svc = service();
        assertFalse(svc.consume("made-up-by-the-model", "b1", ApprovalService.Action.ENABLE_ENCRYPTION).allowed());
        assertFalse(svc.consume(null, "b1", ApprovalService.Action.ENABLE_ENCRYPTION).allowed());
    }

    @Test
    void tokenForAnotherBucketIsRefused() throws IOException {
        var svc = service();
        String token = svc.grant("b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        assertFalse(svc.consume(token, "other-bucket", ApprovalService.Action.ENABLE_ENCRYPTION).allowed());
        assertFalse(svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION).allowed(), "a misused token is burned");
    }

    @Test
    void expiredTokenIsRefused() throws IOException {
        var svc = service();
        String token = svc.grant("b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        clock.advance(Duration.ofMinutes(3));
        var check = svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        assertFalse(check.allowed());
        assertTrue(check.reason().contains("expired"));
    }

    @Test
    void auditLogRecordsEverythingAndNeverTheFullToken() throws IOException {
        var svc = service();
        String token = svc.grant("b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        svc.consume(token, "b1", ApprovalService.Action.ENABLE_ENCRYPTION);
        svc.deny("b2", ApprovalService.Action.ENABLE_ENCRYPTION);
        String log = Files.readString(logFile);
        assertTrue(log.contains("APPROVAL_GRANTED"));
        assertTrue(log.contains("TOKEN_USED"));
        assertTrue(log.contains("TOKEN_REFUSED"));
        assertTrue(log.contains("APPROVAL_DENIED"));
        assertFalse(log.contains(token), "full token must not be written to the log");
        assertEquals(4L, log.lines().count());
    }
}
