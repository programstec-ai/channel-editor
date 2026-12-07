package com.programstec.channeleditor.core;

public class Transponder {
    public int id;
    public int satId;
    public int freq;      // MHz
    public int symbolRate; // kSym/s
    public int polar;
    public Transponder(int id, int satId, int freq, int symbolRate, int polar) {
        this.id = id; this.satId = satId; this.freq = freq; this.symbolRate = symbolRate; this.polar = polar;
    }
    public String label() {
        return freq + " / " + symbolRate;
    }
    public String toString() { return label(); }
}
