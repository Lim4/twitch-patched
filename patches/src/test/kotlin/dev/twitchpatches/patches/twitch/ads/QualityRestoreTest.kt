package dev.twitchpatches.patches.twitch.ads

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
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
        val restore = qualityRestoreMethod(owner, "onQualityRecovered", listOf("Ljava/lang/String;"), "Z", 9, code)
        val instructions = restore.code()

        assertEquals(9, restore.implementation?.registerCount)
        assertEquals(listOf("Ljava/lang/String;"), restore.parameterTypes.map { it.toString() })
        assertEquals("Z", restore.returnType)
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
            .mapNotNull { (it.reference as? MethodReference)?.let { ref -> ref.definingClass to ref.name } }
        val stop = calls.indexOf(wrapper to "stop")
        val load = calls.indexOf(wrapper to "load")
        val setQuality = calls.indexOf(owner to "setQuality")
        val start = calls.indexOf(wrapper to "start")
        assertTrue("order stop=$stop load=$load setQuality=$setQuality start=$start calls=$calls",
            stop >= 0 && stop < load && load < setQuality && setQuality < start)
        assertTrue("concrete target check missing: calls=$calls", calls.contains("Ljava/lang/String;" to "isEmpty"))
        assertTrue("current quality fallback missing: calls=$calls", calls.contains(owner to "quality"))
        val references = instructions.filterIsInstance<ReferenceInstruction>().map { it.reference.toString() }
        assertTrue("BUFFERING must be an accepted state: $references", references.contains("$state->BUFFERING:$state"))
        assertEquals(2, instructions.count { it.opcode == Opcode.RETURN })
        val loadCall = instructions.filter { it.opcode == Opcode.INVOKE_VIRTUAL_RANGE }
            .single {
                val ref = (it as ReferenceInstruction).reference as? MethodReference
                ref != null && ref.definingClass == wrapper && ref.name == "load"
            }
        val range = loadCall as RegisterRangeInstruction
        assertEquals(3, range.startRegister)
        assertEquals(3, range.registerCount)
        val loadReference = (loadCall as ReferenceInstruction).reference as MethodReference
        assertEquals(wrapper, loadReference.definingClass)
        assertEquals(listOf(source, metadata), loadReference.parameterTypes.map { it.toString() })
    }
}
