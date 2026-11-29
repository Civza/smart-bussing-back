package buss.smartbussingapi.Email;

// Template bodies live in Resend; these aliases must match the published templates there.
public enum EmailTemplate {
    USER_CONFIRM("user_confirm"),
    SB_TEAM("sb_team"),
    PAYMENT_REQUESTED("payment_requested"),
    APPLICATION_APPROVED("application_aprove");

    private final String alias;

    EmailTemplate(String alias) {
        this.alias = alias;
    }

    public String alias() {
        return alias;
    }
}
