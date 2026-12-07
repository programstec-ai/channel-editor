package com.programstec.channeleditor.core.tp;

/** The versions of our list the app has already told him about. */
public interface KnownVersions {
    int channelsVersion();
    int satellitesVersion();
    void remember(int channelsVersion, int satellitesVersion);
}
