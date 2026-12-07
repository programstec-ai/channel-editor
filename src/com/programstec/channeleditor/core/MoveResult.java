package com.programstec.channeleditor.core;

public class MoveResult {
    public static final int OK = 0;
    public static final int NO_SELECTION = 1;
    public static final int BAD_INPUT = 2;
    public static final int NAME_NOT_FOUND = 3;
    public static final int NO_CHANGE = 4;

    public int status;
    public int count;
    public int position;

    public MoveResult(int status) { this.status = status; }
}
