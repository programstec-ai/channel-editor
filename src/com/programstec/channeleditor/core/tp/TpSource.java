package com.programstec.channeleditor.core.tp;

/**
 * One place a transponder list can come from. A source is a small module: it
 * knows its address, the kind of document it promises and how to read it, and
 * nothing else in the editor has to change when one is added or swapped.
 */
public interface TpSource {
    /** Stable id, used as the cache key and by the screen to name the source. */
    String id();

    /** The document this source promises, such as "xml" or "html"; anything else is refused. */
    String expectedContentType();

    /** Largest document this source may return. */
    int maxBytes();

    TpResult fetch(Http http, TpCache cache);
}
