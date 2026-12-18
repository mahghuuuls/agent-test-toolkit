package com.mahghuuuls.agenttesttoolkit.bundle;

/**
 * The failure a bundle step must end with to pass. A tolerated failure may happen; this one has
 * to, so a step that succeeds fails its bundle. Matched exactly, by the failure's key or by its
 * whole detail, the two texts a failure's records give, so a reader can copy either from the log.
 * Pure.
 */
public final class ExpectedFailure {

    public static final String BY_KEY = "key";
    public static final String BY_DETAIL = "detail";

    private final String by;
    private final String text;

    private ExpectedFailure(String by, String text) {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("an expected failure must name its " + by);
        }
        this.by = by;
        this.text = text;
    }

    public static ExpectedFailure byKey(String key) {
        return new ExpectedFailure(BY_KEY, key);
    }

    public static ExpectedFailure byDetail(String detail) {
        return new ExpectedFailure(BY_DETAIL, detail);
    }

    /** @param key the failure's key; null when it gave none, and then only a detail can match */
    public boolean matches(String key, String detail) {
        return text.equals(BY_KEY.equals(by) ? key : detail);
    }

    /** What is compared: {@link #BY_KEY} or {@link #BY_DETAIL}. */
    public String getBy() {
        return by;
    }

    public String getText() {
        return text;
    }
}
