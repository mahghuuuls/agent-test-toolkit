package com.mahghuuuls.agenttesttoolkit.tour;

import com.mahghuuuls.agenttesttoolkit.logging.RecordContext;

/** The game's side of a tour: the player who is moved, and their client who takes the pictures. */
public interface TourStage {

    /**
     * Puts the player at the place, keeps them there, and asks their client for its picture.
     *
     * @return null when the picture was asked, else why it could not be
     */
    String visit(TourPlace place);

    /** What became of the picture asked last; null while its client has not said. */
    TourPicture picture();

    /** Why the player is no longer kept at the place, such as {@code died}; null while they are. */
    String interrupted();

    /**
     * Lets the player go and gives them back what the tour took: the first place, dimension and view,
     * whether they flew, and no fall damage.
     *
     * @return whether the player is back; false for a dead player or one who is gone
     */
    boolean comeBack();

    /** Where the tour's records say they were written; read after the player came back. */
    RecordContext.Snapshot context();
}
