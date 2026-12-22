package com.thelads.core.v1_21_1.hud.overlay;

/** Read-only, per-connection time of the last received packet, supplied by the inbound network path (ConnectionActivityMixin). */
public interface PacketActivity121 {
    long lads$lastPacketNanos();
}
