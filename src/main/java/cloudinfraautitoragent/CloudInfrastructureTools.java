package cloudinfraautitoragent;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import java.util.List;

public class CloudInfrastructureTools {

    private final ApprovalService approvals;
    private final Approver approver;

    public CloudInfrastructureTools(ApprovalService approvals, Approver approver) {
        this.approvals = approvals;
        this.approver = approver;
    }

    @Tool("Fetches a list of all S3 buckets and their encryption status")
    public List<String> checkS3Buckets() {
        // In a real scenario, use AWS SDK here: s3Client.listBuckets()
        return List.of("prod-data-bucket: Encrypted", "public-assets: Unencrypted");
    }

    @Tool("Checks if a specific service has Multi-AZ deployment enabled")
    public boolean isMultiAzEnabled(String serviceName) {
        // Logic to check RDS or EC2 configuration
        return false;
    }

    // Human-in-the-loop gate. Returns a one-time approval token, or DENIED.
    @Tool("Ask the human for permission to fix a bucket. Allowed action values: ENABLE_ENCRYPTION. "
            + "Returns an approval token if the human said yes, or the word DENIED if not. "
            + "The token is needed by the fix tool, is valid for one use on this bucket and action only, and expires quickly.")
    public String askPermission(@P("name of the bucket to fix") String bucketName,
                                @P("action to perform, e.g. ENABLE_ENCRYPTION") String action) {
        ApprovalService.Action a;
        try {
            a = ApprovalService.Action.valueOf(action);
        } catch (IllegalArgumentException | NullPointerException e) {
            return "REFUSED: unknown action. Allowed: ENABLE_ENCRYPTION";
        }
        boolean yes = approver.approve("The agent wants to " + a + " on bucket '" + bucketName + "'.");
        if (!yes) {
            approvals.deny(bucketName, a);
            return "DENIED";
        }
        return approvals.grant(bucketName, a);
    }

    // Remediation tool: refuses to run without a valid approval, whatever the model does.
    @Tool("Enables server-side encryption for a specific S3 bucket. "
            + "Requires the approval token returned by askPermission for this exact bucket.")
    public String enableS3Encryption(@P("name of the bucket") String bucketName,
                                     @P("approval token from askPermission") String approvalToken) {
        ApprovalService.Check check = approvals.consume(approvalToken, bucketName, ApprovalService.Action.ENABLE_ENCRYPTION);
        if (!check.allowed()) {
            return "REFUSED: " + check.reason() + ". Ask the human with askPermission first.";
        }
        // Real-world: Use AWS/Azure SDK
        return "SUCCESS: Encryption enabled for " + bucketName;
    }
}
