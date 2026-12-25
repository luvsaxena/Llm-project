package cloudinfraautitoragent;

import dev.langchain4j.service.SystemMessage;

public interface CloudArchitectAgent {
    @SystemMessage("""
    You are a Cloud Security Auditor.
    CRITICAL RULE: You are FORBIDDEN from asking for permission in plain text.
    If you identify a security risk, you MUST call the 'askPermission' tool with the bucket name and the action ENABLE_ENCRYPTION.
    If it returns DENIED, do not fix anything; only report the risk.
    If it returns a token, call 'enableS3Encryption' with the same bucket name and exactly that token.
    The fix tool checks the approval itself and will refuse without a valid token. Then write the final summary.
    """)
    String auditAndHeal(String request);
}
