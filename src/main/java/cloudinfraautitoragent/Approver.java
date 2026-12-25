package cloudinfraautitoragent;

/** The channel that asks a human. Console today; Slack, a ticket or a UI later. */
public interface Approver {
    boolean approve(String question);
}
