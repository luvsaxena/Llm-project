package cloudinfraautitoragent;

import java.util.Scanner;

public class ConsoleApprover implements Approver {
    private final Scanner scanner = new Scanner(System.in);

    @Override
    public boolean approve(String question) {
        System.out.println("\n[ACTION REQUIRED]: " + question);
        System.out.print("Do you approve this action? (yes/no): ");
        return scanner.nextLine().trim().equalsIgnoreCase("yes");
    }
}
