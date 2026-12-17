package dev.twitchpatches.patches.twitch.ads

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import dev.twitchpatches.patches.twitch.reload.nativeReloadMethod
import dev.twitchpatches.patches.twitch.shared.NativePlayerCore
import dev.twitchpatches.patches.twitch.shared.code
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityRestoreTest {
    private val owner = "Lsynthetic/Player;"
    private val holder = "Lsynthetic/Holder;"
    private val wrapper = "Lsynthetic/Wrapper;"
    private val source = "Lsynthetic/Source;"
    private val metadata = "Lsynthetic/Metadata;"
    private val metadataOwner = "Lsynthetic/MetadataOwner;"
    private val state = "Lsynthetic/State;"
    private val flow = "Lsynthetic/Flow;"
    private val valueFlow = "Lsynthetic/ValueFlow;"
    private val model = "Lsynthetic/Model;"

    private fun method(definingClass: String, name: String, parameters: List<String>, returns: String) =
        ImmutableMethod(definingClass, name, parameters.map { ImmutableMethodParameter(it, null, null) },
            returns, 1, null, null, null)

    private val core = NativePlayerCore(
        ownerType = owner,
        constructor = method(owner, "<init>", emptyList(), "V"),
        playable = ImmutableFieldReference(owner, "playable", "Ltv/twitch/android/models/Playable;"),
        player = ImmutableFieldReference(owner, "player", holder),
        wrapper = ImmutableFieldReference(holder, "wrapper", wrapper),
        media = ImmutableFieldReference(wrapper, "media", "Lcom/amazonaws/ivs/player/MediaPlayer;"),
        source = ImmutableFieldReference(wrapper, "source", source),
        metadataOwner = ImmutableFieldReference(holder, "metadataOwner", metadataOwner),
        metadata = ImmutableFieldReference(metadataOwner, "metadata", metadata),
        load = method(wrapper, "load", listOf(source, metadata), "V"),
        quality = method(owner, "quality", emptyList(), "Ljava/lang/String;"),
        setQuality = method(owner, "setQuality", listOf("Ljava/lang/String;"), "V"),
        state = method(wrapper, "getState", emptyList(), state),
        released = method(owner, "release", emptyList(), "V"),
        castFlow = ImmutableFieldReference(owner, "castFlow", flow),
        castValueFlow = ImmutableFieldReference(flow, "castValueFlow", valueFlow),
        castValue = ImmutableMethodReference(valueFlow, "getValue", emptyList(), "Ljava/lang/Object;"),
        castType = model,
    )

    @Test fun reloadsTheCurrentLiveSourceWithTheSelectedQuality() {
        val releasedField = "$owner->qualityRestoreReleased:Z"
        val code = qualityRestoreCode(core, releasedField)
        val restore = qualityRestoreMethod(owner, "onQualityRecovered", 8, code)
        val instructions = restore.code()

        assertEquals(8, restore.implementation?.registerCount)
        val fields = instructions.filterIsInstance<ReferenceInstruction>().filterIsInstance<TwoRegisterInstruction>()
        fun fieldRead(reference: String): Pair<Int, Int> {
            val read = fields.single { (it as ReferenceInstruction).reference.toString() == reference }
            return read.registerA to read.registerB
        }
        assertEquals(4 to 3, fieldRead("$wrapper->source:$source"))
        assertEquals(5 to 2, fieldRead("$holder->metadataOwner:$metadataOwner"))
        assertEquals(5 to 5, fieldRead("$metadataOwner->metadata:$metadata"))

        val invokeOpcodes = setOf(Opcode.INVOKE_INTERFACE, Opcode.INVOKE_VIRTUAL, Opcode.INVOKE_VIRTUAL_RANGE)
        val calls = instructions.filterIsInstance<ReferenceInstruction>()
            .filter { it.opcode in invokeOpcodes }
            .map { it.reference.toString() }
        val loader = "$wrapper->load($source,$metadata)V"
        val stop = calls.indexOf("$wrapper->stop()V")
        val load = calls.indexOf(loader)
        val setQuality = calls.indexOf("$owner->setQuality(Ljava/lang/String;)V")
        val start = calls.indexOf("$wrapper->start()V")
        assertTrue("order stop=$stop load=$load setQuality=$setQuality start=$start calls=$calls",
            stop >= 0 && stop < load && load < setQuality && setQuality < start)
        val range = instructions.filter { it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
            .single { (it as ReferenceInstruction).reference.toString() == loader } as RegisterRangeInstruction
        assertEquals(3, range.startRegister)
        assertEquals(3, range.registerCount)
    }
}
