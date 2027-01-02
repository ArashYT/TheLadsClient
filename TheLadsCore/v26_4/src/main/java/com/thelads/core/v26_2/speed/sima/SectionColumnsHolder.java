package com.thelads.core.v26_2.speed.sima;

/** An entity section storage that keeps sorted copies of its rows (sim.sectionIndex). */
public interface SectionColumnsHolder {
    /** The copies. Ask {@link SectionColumns#usable()} before each read. */
    SectionColumns lads$speed$sima$columns();
}
