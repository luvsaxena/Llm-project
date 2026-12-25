package cloudinfraautitoragent;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** Tests the tools directly, with no LLM: this is what the model would be calling. */
class CloudInfrastructureToolsTest {

    private CloudInfrastructureTools tools(boolean humanSaysYes) throws IOException {
        var clock = Clock.systemUTC();
        var audit = new AuditLog(Files.createTempFile("audit", ".log"), clock);
        var approvals = new ApprovalService(clock, Duration.ofMinutes(2), audit);
        return new CloudInfrastructureTools(approvals, question -> humanSaysYes);
    }

    @Test
    void fixWithoutApprovalIsRefusedEvenIfModelSkipsAskPermission() throws IOException {
        var t = tools(true);
        String result = t.enableS3Encryption("public-assets", "anything");
        assertTrue(result.startsWith("REFUSED"));
    }

    @Test
    void approvedFixWorksOnceThenIsRefused() throws IOException {
        var t = tools(true);
        String token = t.askPermission("public-assets", "ENABLE_ENCRYPTION");
        assertNotEquals("DENIED", token);
        assertTrue(t.enableS3Encryption("public-assets", token).startsWith("SUCCESS"));
        assertTrue(t.enableS3Encryption("public-assets", token).startsWith("REFUSED"));
    }

    @Test
    void humanSaysNoGivesNoToken() throws IOException {
        var t = tools(false);
        assertEquals("DENIED", t.askPermission("public-assets", "ENABLE_ENCRYPTION"));
    }

    @Test
    void tokenForOneBucketCannotFixAnother() throws IOException {
        var t = tools(true);
        String token = t.askPermission("public-assets", "ENABLE_ENCRYPTION");
        assertTrue(t.enableS3Encryption("prod-data-bucket", token).startsWith("REFUSED"));
    }

    @Test
    void unknownActionIsRejected() throws IOException {
        var t = tools(true);
        assertTrue(t.askPermission("public-assets", "DELETE_BUCKET").startsWith("REFUSED"));
    }
}
