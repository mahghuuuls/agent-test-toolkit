package com.mahghuuuls.agenttesttoolkit.walk;

/** What the owner said of one place. Only {@link #NONE} is ever written by the toolkit itself. */
public final class WalkAnswer {

    public static final String GOOD = "good";
    public static final String WRONG = "wrong";
    public static final String NOT_ANSWERED = "notAnswered";
    static final WalkAnswer NONE = new WalkAnswer(NOT_ANSWERED, null, null, null);

    private final String answer;
    private final String note;
    private final String file;
    private final String pictureReason;

    WalkAnswer(String answer, String note, String file, String pictureReason) {
        this.answer = answer;
        this.note = note;
        this.file = file;
        this.pictureReason = pictureReason;
    }

    WalkAnswer withNote(String text) {
        return new WalkAnswer(answer, text, file, pictureReason);
    }

    public String getAnswer() {
        return answer;
    }

    /** The owner's own words; null without any. */
    public String getNote() {
        return note;
    }

    /** The picture of a wrong place; null when there is none. */
    public String getFile() {
        return file;
    }

    /** Why a wrong place has no picture. */
    public String getPictureReason() {
        return pictureReason;
    }
}
