package com.programstec.channeleditor.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Why a channel counts as broken, worked out only from what the file itself holds:
 * no video and no audio stream, the same service id twice on one transponder, or a
 * transponder the file does not have. A file that stores no PIDs or no service ids
 * says nothing about those two, so nothing is claimed for it.
 */
public final class Broken {
    public static final int NO_STREAMS = 1;
    public static final int DUP_SID = 2;
    public static final int EMPTY_TP = 4;

    private final Map<Integer, Integer> servicesPerTp = new HashMap<Integer, Integer>();
    private final Map<String, Integer> sidPerTp = new HashMap<String, Integer>();
    private final Set<Integer> knownTps = new HashSet<Integer>();

    public Broken(ChannelStore store) {
        for (Transponder t : store.transponders()) knownTps.add(Integer.valueOf(t.id));
        for (int type = 0; type <= 1; type++) {
            for (Channel c : store.all(type)) {
                Integer tp = Integer.valueOf(c.tpId);
                Integer n = servicesPerTp.get(tp);
                servicesPerTp.put(tp, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
                if (c.sid > 0) {
                    String key = c.tpId + ":" + c.sid;
                    Integer k = sidPerTp.get(key);
                    sidPerTp.put(key, Integer.valueOf(k == null ? 1 : k.intValue() + 1));
                }
            }
        }
    }

    public int mask(Channel c) {
        int m = 0;
        if (c.videoPid >= 0 && c.audioPid >= 0 && c.videoPid == 0 && c.audioPid == 0) m |= NO_STREAMS;
        if (c.sid > 0) {
            Integer n = sidPerTp.get(c.tpId + ":" + c.sid);
            if (n != null && n.intValue() > 1) m |= DUP_SID;
        }
        if (!knownTps.contains(Integer.valueOf(c.tpId))) m |= EMPTY_TP;
        return m;
    }

    public boolean isBroken(Channel c) { return mask(c) != 0; }
}
