# Retained native-gallery configuration libraries

These two files are extracted from the production-pinned MIT
Screenshot Viewer1.3.6-fabric-mc26.2 jar. They are explicit build inputs because
that exact CatConfig-MC Minecraft26.2 coordinate is not in Maven Central.

- catconfig-mc-26.2-0.2.1.jar is nested in the release core, and itself contains
  META-INF/jars/catconfig-0.3.0.jar as declared by its original Fabric metadata.
  The copy here has one class reference patched for 26.3 (see below).
- catconfig-0.3.0.jar is an extracted compile-classpath input; it is not nested a
  second time by Lads.
- Licenses are in src/main/resources/assets/theladscore/licenses/CatConfig-LICENSE.txt
  and CatConfig-MC-LICENSE.txt.
- Complete provenance and hashes: docs/NATIVE_SCREENSHOTS_26_2.md at repository root.

The gallery implementation is rebuilt from native Lads source; these libraries
provide configuration serialization and editor controls only.

## CatConfig-MC for Minecraft 26.4 (this folder)

`catconfig-mc-26.4-0.2.1.jar` here is rebuilt from the MIT upstream `LGatodu47/CatConfigMC` (`26.1x` branch) against Minecraft 26.4 (`javac --release 25`), preserving the original `assets/catconfigmc`, `pack.mcmeta`, `icon.png`, and nested `META-INF/jars/catconfig-0.3.0.jar` (with `fabric.mod.json` updated to `26.4`).

Changes applied to compile cleanly against Minecraft 26.4:
- `BuiltinWidgets.java`, `OldEditBox.java`: `Mth.clamp(...)` -> `Math.clamp(...)`.
- `OldEditBox.java`: `RenderPipelines.GUI_TEXTURED` -> `GuiPipeline.TEXTURED`; `extractWidgetRenderState(GuiGraphicsExtractor)`.
- `ModConfigScreen.java`, `ConfigSideSelectionScreen.java`: `extractRenderState(GuiGraphicsExtractor)`, `this.minecraft.setScreen(...)` -> `this.minecraft.gui.setScreen(...)`, opaque ARGB `0xFFFFFFFF` title color.
- `ConfigOptionListWidget.java`: `extractContent(GuiGraphicsExtractor, boolean)` reading `context.mouseX()` / `context.mouseY()`, and 1-arg `widget.extractRenderState(context)`.
