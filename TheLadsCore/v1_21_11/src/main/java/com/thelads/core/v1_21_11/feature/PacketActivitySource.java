package com.thelads.core.v1_21_11.feature;

/** Read-only, per-connection timestamp supplied by the actual inbound network path. */
public interface PacketActivitySource {
    long lads$lastPacketNanos();
}
