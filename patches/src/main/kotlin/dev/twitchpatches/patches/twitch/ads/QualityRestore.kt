package dev.twitchpatches.patches.twitch.ads

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableField
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import dev.twitchpatches.patches.twitch.shared.*

internal const val QUALITY_RESTORE_HOST = "Ldev/twitchpatches/extension/ads/QualityRestoreHost;"
private const val QUALITY_RESTORE_RUNTIME = "Ldev/twitchpatches/extension/ads/QualityRestoreRuntime;"

internal fun qualityRestoreMethod(owner: String, name: String, parameters: List<String>, returns: String,
        registers: Int, code: String): MutableMethod {
    val flags = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value
    return ImmutableMethod(owner, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returns,
        flags, null, null, MutableMethodImplementation(registers)).toMutable().apply {
        addInstructionsWithLabels(0, code)
    }
}

internal fun qualityRestoreCode(p: NativePlayerCore, releasedField: String) = """
    iget-boolean v1, p0, $releasedField
    if-nez v1, :done
    iget-object v1, p0, ${p.playable}
    instance-of v1, v1, Ltv/twitch/android/models/streams/StreamModel;
    if-eqz v1, :done
    iget-object v1, p0, ${p.castFlow}
    iget-object v1, v1, ${p.castValueFlow}
    invoke-interface {v1}, ${p.castValue}
    move-result-object v1
    instance-of v1, v1, ${p.castType}
    if-nez v1, :done
    iget-object v2, p0, ${p.player}
    if-eqz v2, :done
    iget-object v3, v2, ${p.wrapper}
    if-eqz v3, :done
    iget-object v4, v3, ${p.source}
    if-eqz v4, :done
    iget-object v1, v3, ${p.media}
    if-eqz v1, :done
    invoke-virtual {v3}, ${p.state.reference}
    move-result-object v1
    sget-object v6, ${p.state.returnType}->PLAYING:${p.state.returnType}
    if-eq v1, v6, :ready
    sget-object v6, ${p.state.returnType}->PAUSED:${p.state.returnType}
    if-eq v1, v6, :ready
    sget-object v6, ${p.state.returnType}->BUFFERING:${p.state.returnType}
    if-ne v1, v6, :done
    :ready
    if-eqz p1, :current
    invoke-virtual {p1}, Ljava/lang/String;->isEmpty()Z
    move-result v0
    if-eqz v0, :current
    move-object v1, p1
    goto :quality_ready
    :current
    invoke-virtual {p0}, ${p.quality.reference}
    move-result-object v1
    :quality_ready
    if-eqz v1, :done
    iget-object v5, v2, ${p.metadataOwner}
    iget-object v5, v5, ${p.metadata}
    invoke-virtual {v3}, ${p.wrapper.type}->stop()V
    invoke-virtual/range {v3 .. v5}, ${p.load.reference}
    invoke-virtual {p0, v1}, ${p.setQuality.reference}
    invoke-virtual {v3}, ${p.wrapper.type}->start()V
    const/4 v0, 0x1
    return v0
    :done
    const/4 v0, 0x0
    return v0
"""

/**
 * Reapplies the selected quality on the native player after the ad blocker had to serve a lower
 * rendition. The reload mirrors Twitch's own reload path, including its identity guards: stop,
 * load the current source, select the concrete requested quality again and start. Lifecycle
 * checks keep released, idle or no longer current players intact; buffering players are reloaded
 * because an ad transition often leaves the player in that state.
 */
internal fun BytecodePatchContext.installQualityRestore(p: NativePlayerCore) {
    val vm = mutableClassDefBy(p.ownerType)
    if (QUALITY_RESTORE_HOST in vm.interfaces || vm.fields.any { it.name == "qualityRestoreReleased" } ||
        vm.methods.any { it.name == "onQualityRecovered" || it.name == "releaseQualityRestore" }) {
        throw PatchException("Ads: quality restore bridge already exists.")
    }
    vm.interfaces.add(QUALITY_RESTORE_HOST)
    val releasedField = "${vm.type}->qualityRestoreReleased:Z"
    vm.fields.add(ImmutableField(vm.type, "qualityRestoreReleased", "Z", AccessFlags.PRIVATE.value, null, null, null).toMutable())
    vm.methods.add(qualityRestoreMethod(vm.type, "onQualityRecovered", listOf("Ljava/lang/String;"), "Z", 9,
        qualityRestoreCode(p, releasedField)))
    vm.methods.add(qualityRestoreMethod(vm.type, "releaseQualityRestore", emptyList(), "V", 2, """
        const/4 v0, 0x1
        iput-boolean v0, p0, $releasedField
        return-void
    """))
    val release = vm.methods.single { it.reference == p.released.reference }
    release.addInstructions(0, "invoke-virtual/range {p0 .. p0}, ${vm.type}->releaseQualityRestore()V")
    val constructor = vm.methods.single { it.reference == p.constructor.reference }
    constructor.code().withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }.asReversed().forEach {
        constructor.insertAtReturn(it, "invoke-static/range {p0 .. p0}, $QUALITY_RESTORE_RUNTIME->attach($QUALITY_RESTORE_HOST)V")
    }
}
