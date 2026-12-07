package com.programstec.channeleditor.core.tp;

import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;

import java.util.ArrayList;
import java.util.List;

/**
 * What a merge would do, worked out before anything is written. Nothing in the
 * plan deletes a channel or a transponder: what the file has and the list does not
 * is shown, and left alone.
 */
public class MergePlan {
    public static final int READY = 0;
    /** The file type keeps its transponders inside its channels, so a new one cannot be stored. */
    public static final int CANNOT_ADD = 1;

    /** One parameter change on a transponder the file already has. */
    public static final class Change {
        public final Transponder tp;
        public final int newFreq;
        public final int newSr;
        public final int newPolar;
        public final String satLabel;

        public Change(Transponder tp, int newFreq, int newSr, int newPolar, String satLabel) {
            this.tp = tp;
            this.newFreq = newFreq;
            this.newSr = newSr;
            this.newPolar = newPolar;
            this.satLabel = satLabel == null ? "" : satLabel;
        }

        public String oldParams() { return tp.freq + " / " + tp.symbolRate + " / " + TpEntry.polarText(tp.polar); }

        public String newParams() { return newFreq + " / " + newSr + " / " + TpEntry.polarText(newPolar); }
    }

    public int status = READY;
    /** Satellites the file does not have, in tenths of a degree; the id is not assigned yet. */
    public final List<Satellite> newSatellites = new ArrayList<Satellite>();
    /** Transponders to add, each with the position of its satellite. */
    public final List<TpEntry> newEntries = new ArrayList<TpEntry>();
    public final List<Change> changes = new ArrayList<Change>();
    /** Transponders the file has that the list does not; shown, never removed. */
    public final List<Transponder> extras = new ArrayList<Transponder>();
    /** Positions in the list that cannot be matched because the file does not say where its satellites are. */
    public final List<Integer> blockedPositions = new ArrayList<Integer>();
    /** Positions that are new to the file but that this file type cannot store a new satellite for. */
    public final List<Integer> unsupportedPositions = new ArrayList<Integer>();

    public boolean isEmpty() {
        return newEntries.isEmpty() && changes.isEmpty() && newSatellites.isEmpty();
    }

    public int addCount() { return newEntries.size(); }

    public int changeCount() { return changes.size(); }
}
