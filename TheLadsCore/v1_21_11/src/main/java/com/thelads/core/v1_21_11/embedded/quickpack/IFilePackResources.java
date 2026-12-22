// Derived from quick-pack 1.4.0 by Drex (commit b80dac1, MIT); see META-INF/lads-sources/quickpack/LICENSE.
package com.thelads.core.v1_21_11.embedded.quickpack;

import com.thelads.core.perf.ZipCentralDirIndex;

public interface IFilePackResources {
    void quick_pack$initializeIndex(ZipCentralDirIndex index, String prefix);
}
