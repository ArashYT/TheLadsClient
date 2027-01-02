package com.thelads.core.v26_2.speed.gpub.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.thelads.core.perf.speed.SpeedFeature;
import com.thelads.core.perf.speed.gpub.StopLedger;
import com.thelads.core.v26_2.speed.SpeedMixin;
import com.thelads.core.v26_2.speed.gpub.StopKeeper;
import com.thelads.core.v26_2.speed.gpub.VulkanStops;
import java.nio.ByteBuffer;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * gpu.stops: the full barrier after a pass or a copy is owed instead of made. Every command, known or not, fetches the command
 * list through commandBuffer(), so an owed stop is made there unless the command was checked against the ledger first; ending the
 * list makes it too. Without both of those places working nothing is ever left owed.
 */
@SpeedMixin(feature = "gpu.stops", rivals = {"sodium", "embeddium", "iris", "oculus", "vulkanmod", "canvas", "nvidium"})
@Mixin(VulkanCommandEncoder.class)
public abstract class EncoderStopsMixin implements StopKeeper {
    @Shadow private VkCommandBuffer currentCommandBuffer;
    @Shadow private VulkanRenderPass currentRenderPass;

    @Unique private StopLedger lads$speed$gpub$stops;
    @Unique private boolean lads$speed$gpub$sawCommand;
    @Unique private boolean lads$speed$gpub$sawEnd;

    /** Made on first use: the encoder's own constructor already runs some of the methods below. */
    @Override
    public StopLedger lads$speed$gpub$ledger() {
        StopLedger ledger = this.lads$speed$gpub$stops;
        if (ledger == null) this.lads$speed$gpub$stops = ledger = new StopLedger();
        return ledger;
    }

    @Override
    public void lads$speed$gpub$stopNow() {
        StopLedger ledger = this.lads$speed$gpub$ledger();
        if (ledger.owed() && this.currentCommandBuffer != null) lads$speed$gpub$barrier(this.currentCommandBuffer);
        ledger.stopMade();
    }

    @Unique
    private static void lads$speed$gpub$barrier(VkCommandBuffer list) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VulkanCommandEncoder.memoryBarrier(list, stack);
        }
    }

    @Unique
    private boolean lads$speed$gpub$ready() {
        return this.lads$speed$gpub$sawCommand && this.lads$speed$gpub$sawEnd && SpeedFeature.GPU_STOPS.on();
    }

    // ---- where an owed stop is made; also while the feature is off, in case it was just switched off ----

    @ModifyReturnValue(method = "commandBuffer", at = @At("RETURN"))
    private VkCommandBuffer lads$speed$gpub$beforeCommand(VkCommandBuffer list) {
        this.lads$speed$gpub$sawCommand = true;
        StopLedger ledger = this.lads$speed$gpub$ledger();
        if (ledger.stopDue()) {
            lads$speed$gpub$barrier(list);
            ledger.stopMade();
        }
        return list;
    }

    @Inject(method = "endCommandBuffer", at = @At("HEAD"))
    private void lads$speed$gpub$beforeEnd(CallbackInfo ci) {
        this.lads$speed$gpub$sawEnd = true;
        if (this.currentRenderPass == null) this.lads$speed$gpub$stopNow(); // inside a pass the game throws
    }

    // ---- where the game makes its stops ----

    @WrapOperation(method = "submitRenderPass", at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void lads$speed$gpub$afterPass(VulkanCommandEncoder self, MemoryStack stack, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) {
            this.lads$speed$gpub$ledger().passDone();
            return;
        }
        original.call(self, stack);
        this.lads$speed$gpub$ledger().stopMade();
    }

    @WrapOperation(
        method = {"clearColorTexture", "clearColorAndDepthTextures", "clearDepthTexture", "clearStencilTexture", "writeToBuffer", "copyToBuffer", "writeToTexture", "copyTextureToTexture"},
        at = @At(value = "INVOKE", target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"))
    private void lads$speed$gpub$afterCommand(VulkanCommandEncoder self, MemoryStack stack, Operation<Void> original) {
        if (this.lads$speed$gpub$ledger().commandDone()) return;
        original.call(self, stack);
        this.lads$speed$gpub$ledger().stopMade();
    }

    // ---- what the commands touch ----

    @Inject(method = "createRenderPass", at = @At("RETURN"))
    private void lads$speed$gpub$passTargets(RenderPassDescriptor descriptor, CallbackInfoReturnable<RenderPassBackend> cir) {
        if (SpeedFeature.GPU_STOPS.on()) VulkanStops.attachments(this.lads$speed$gpub$ledger(), descriptor);
        else this.lads$speed$gpub$ledger().loseTrack();
    }

    @WrapMethod(method = "clearColorTexture")
    private void lads$speed$gpub$clearColor(GpuTexture color, Vector4fc value, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, color, color);
        try {
            original.call(color, value);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "clearColorAndDepthTextures")
    private void lads$speed$gpub$clearBoth(GpuTexture color, Vector4fc value, GpuTexture depth, double depthValue, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, color, depth);
        try {
            original.call(color, value, depth, depthValue);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "clearDepthTexture")
    private void lads$speed$gpub$clearDepth(GpuTexture depth, double value, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, depth, depth);
        try {
            original.call(depth, value);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "clearStencilTexture")
    private void lads$speed$gpub$clearStencil(GpuTexture stencil, byte value, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, stencil, stencil);
        try {
            original.call(stencil, value);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "writeToBuffer")
    private void lads$speed$gpub$writeBuffer(GpuBufferSlice target, ByteBuffer data, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.upload(this, target, data.remaining());
        try {
            original.call(target, data);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "copyToBuffer")
    private void lads$speed$gpub$copyBuffer(GpuBufferSlice source, GpuBufferSlice target, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.copy(this, source, target);
        try {
            original.call(source, target);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "writeToTexture")
    private void lads$speed$gpub$writePicture(GpuTexture target, ByteBuffer data, int mip, int layer, int x, int y, int width, int height, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, target, target);
        try {
            original.call(target, data, mip, layer, x, y, width, height);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }

    @WrapMethod(method = "copyTextureToTexture")
    private void lads$speed$gpub$copyPicture(GpuTexture source, GpuTexture target, int mip, int x, int y, int sourceX, int sourceY, int width, int height, Operation<Void> original) {
        if (this.lads$speed$gpub$ready()) VulkanStops.picture(this, source, target);
        try {
            original.call(source, target, mip, x, y, sourceX, sourceY, width, height);
        } finally {
            this.lads$speed$gpub$ledger().commandLeft();
        }
    }
}
