package com.programstec.channeleditor.core;

public class Satellite {
    /** No orbital position is stored in this file, so a position can never be matched. */
    public static final int NO_POSITION = Integer.MIN_VALUE;

    public int id;
    public String name;
    public int sortNum;
    /** Orbital position in tenths of a degree, east positive: 13.0E is 130, 7.0W is -70. */
    public int posTenths = NO_POSITION;

    public Satellite(int id, String name, int sortNum) {
        this.id = id; this.name = name; this.sortNum = sortNum;
    }

    public Satellite(int id, String name, int sortNum, int posTenths) {
        this(id, name, sortNum);
        this.posTenths = posTenths;
    }

    public boolean hasPosition() { return posTenths != NO_POSITION; }

    public String toString() { return name; }
}
