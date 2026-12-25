package cloudinfraautitoragent;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-time approval tokens. A token is only a random key; what it allows (which bucket,
 * which action, until when) is stored on the server side in the map.
 * The model never creates a token: it only receives one after a human said yes.
 */
public class ApprovalService {

    public enum Action { ENABLE_ENCRYPTION }

    private record Approval(String bucket, Action action, Instant expiresAt) {}

    public record Check(boolean allowed, String reason) {
        static Check ok() { return new Check(true, "approved"); }
        static Check refused(String why) { return new Check(false, why); }
    }

    private final ConcurrentHashMap<String, Approval> approvals = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;
    private final Duration ttl;
    private final AuditLog audit;

    public ApprovalService(Clock clock, Duration ttl, AuditLog audit) {
        this.clock = clock;
        this.ttl = ttl;
        this.audit = audit;
    }

    /** Called after a human said yes. Returns the one-time token. */
    public String grant(String bucket, Action action) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        approvals.put(token, new Approval(bucket, action, Instant.now(clock).plus(ttl)));
        audit.record("APPROVAL_GRANTED", bucket, action.name(), token, "expires in " + ttl.toSeconds() + "s");
        return token;
    }

    public void deny(String bucket, Action action) {
        audit.record("APPROVAL_DENIED", bucket, action.name(), null, "human said no");
    }

    /**
     * Checks and consumes the token in one step. remove() returns the entry and deletes it
     * atomically, so two calls can never both use the same token. A token presented for the
     * wrong bucket or action is burned too (the safe choice: ask the human again).
     */
    public Check consume(String token, String bucket, Action action) {
        Approval a = token == null ? null : approvals.remove(token);
        if (a == null) return refuse(token, bucket, action, "no valid approval (unknown or already used token)");
        if (Instant.now(clock).isAfter(a.expiresAt())) return refuse(token, bucket, action, "approval expired");
        if (!a.bucket().equals(bucket) || a.action() != action)
            return refuse(token, bucket, action, "approval was for " + a.action() + " on " + a.bucket());
        audit.record("TOKEN_USED", bucket, action.name(), token, "action allowed");
        return Check.ok();
    }

    private Check refuse(String token, String bucket, Action action, String why) {
        audit.record("TOKEN_REFUSED", bucket, action.name(), token, why);
        return Check.refused(why);
    }
}
