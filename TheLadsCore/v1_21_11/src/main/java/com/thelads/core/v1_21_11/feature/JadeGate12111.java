package com.thelads.core.v1_21_11.feature;

import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;

/**
 * The Jade switch for the pack's Jade jar (Fabric "jade" entrypoint, so only Jade loads this class). With the module off, which
 * includes servers that ban it or whose rules are unknown, Jade is given no target: it draws nothing and requests no server data.
 */
public final class JadeGate12111 implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.addRayTraceCallback(10000, (hit, accessor, original) -> NativeFeatures.enabled("Jade") ? accessor : null);
    }
}
