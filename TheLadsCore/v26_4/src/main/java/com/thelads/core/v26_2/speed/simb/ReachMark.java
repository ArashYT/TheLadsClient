package com.thelads.core.v26_2.speed.simb;

/** On a chunk section: may it hold a block whose collision shape leaves its own cell (fence, wall, moving piston)? */
public interface ReachMark {
    boolean lads$speed$simb$mayReachOut();
}
