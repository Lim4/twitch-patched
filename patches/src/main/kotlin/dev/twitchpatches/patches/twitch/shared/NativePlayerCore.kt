package dev.twitchpatches.patches.twitch.shared

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private object LivePlayerOwnerConstructorFingerprint : Fingerprint(
    name = "<init>",
    strings = listOf("VerticalTheatrePlayable", "VerticalTheatre", "video_cc"),
)

internal data class NativePlayerCore(
    val ownerType: String, val constructor: Method,
    val playable: FieldReference, val player: FieldReference, val wrapper: FieldReference,
    val media: FieldReference, val source: FieldReference, val metadataOwner: FieldReference,
    val metadata: FieldReference, val load: Method, val quality: Method, val setQuality: Method,
    val state: Method, val released: Method,
    val castFlow: FieldReference, val castValueFlow: FieldReference, val castValue: MethodReference,
    val castType: String,
)

/**
 * Resolves the native vertical player owner and its IVS wrapper. Shared by the reload and ad
 * patches so both operate on the same members without depending on each other.
 */
internal fun BytecodePatchContext.resolveNativePlayerCore(): NativePlayerCore {
    val constructor = LivePlayerOwnerConstructorFingerprint.originalMethod
    val vm = classDefBy(constructor.definingClass)
    val quality = vm.methods.filter { method ->
        method.isInstance(emptyList(), "Ljava/lang/String;") && method.hasStrings("auto") &&
            method.references().any { it is MethodReference && it.name == "isAutoQualityMode" } &&
            method.references().any { it is MethodReference && it.definingClass == "Lcom/amazonaws/ivs/player/Quality;" && it.name == "getName" }
    }.uniqueHook("native selected quality getter")
    val player = quality.references().filterIsInstance<FieldReference>().filter { it.definingClass == vm.type }
        .distinctBy { it.toString() }.uniqueHook("native player instance field")
    val wrapper = quality.references().filterIsInstance<FieldReference>().filter { it.definingClass == player.type }
        .distinctBy { it.toString() }.uniqueHook("native player wrapper field")
    val media = quality.references().filterIsInstance<FieldReference>().filter {
        it.definingClass == wrapper.type && it.type == "Lcom/amazonaws/ivs/player/MediaPlayer;"
    }.uniqueHook("native IVS media field")
    val load = classDefBy(wrapper.type).methods.filter { method ->
        method.returnType == "V" && method.parameterTypes.size == 2 &&
            method.references().any { it is MethodReference && it.name == "setSessionConfig" &&
                it.parameterTypes == listOf("Lcom/amazonaws/ivs/player/SessionConfig;") } &&
            method.references().any { it is MethodReference && it.name == "load" &&
                it.definingClass == media.type }
    }.uniqueHook("native source load action")
    val source = load.references().filterIsInstance<FieldReference>().filter {
        it.definingClass == wrapper.type && it.type == load.parameterTypes[0]
    }.distinctBy { it.toString() }.uniqueHook("native current source descriptor")
    val playerLoad = classDefBy(player.type).methods.filter {
        it.isInstance(load.parameterTypes.map { p -> p.toString() }, "V") &&
            it.references().any { ref -> ref.toString() == load.reference }
    }.uniqueHook("native tracked source load")
    val trackerCall = playerLoad.references().filterIsInstance<MethodReference>().filter {
        it.parameterTypes == listOf(load.parameterTypes[1]) && it.returnType == "V"
    }.uniqueHook("native source metadata tracking")
    val metadataOwner = playerLoad.references().filterIsInstance<FieldReference>().filter { it.type == trackerCall.definingClass }
        .uniqueHook("native metadata owner field")
    val metadata = classDefBy(trackerCall.definingClass).fields.filter { it.type == load.parameterTypes[1] }
        .uniqueHook("native current source metadata")
    val playable = vm.fields.filter { it.type == "Ltv/twitch/android/models/Playable;" }
        .uniqueHook("native current playable")
    val setQuality = vm.methods.filter { it.isInstance(listOf("Ljava/lang/String;"), "V") }
        .uniqueHook("native selected quality action")
    val castFlow = setQuality.references().filterIsInstance<FieldReference>().filter {
        it.definingClass == vm.type && it.toString() !in setOf(player.toString(), playable.toString())
    }.uniqueHook("native remote playback flow")
    val castValueFlow = setQuality.references().filterIsInstance<FieldReference>().filter { it.definingClass == castFlow.type }
        .uniqueHook("native remote playback state flow")
    val castValue = setQuality.references().filterIsInstance<MethodReference>().filter { it.name == "getValue" }
        .uniqueHook("native remote playback state value")
    val castType = setQuality.code().filter { it.opcode == Opcode.INSTANCE_OF }.mapNotNull {
        ((it as? ReferenceInstruction)?.reference as? TypeReference)?.type
    }.filter { it != "Ltv/twitch/android/models/streams/StreamModel;" }.uniqueHook("native remote playback model")
    val state = classDefBy(wrapper.type).methods.filter { it.name == "getState" && it.parameterTypes.isEmpty() }
        .uniqueHook("native playback state getter")
    val released = vm.methods.filter { method ->
        method.isInstance(emptyList(), "V") && method.references().any { ref ->
            ref is MethodReference && ref.definingClass == vm.superclass && ref.parameterTypes.isEmpty() && ref.returnType == "V"
        } && method.hasStrings("VerticalTheatre")
    }.uniqueHook("native player release")
    for (field in listOf(playable, player, wrapper, media, source, metadataOwner, metadata, castFlow, castValueFlow)) {
        val definition = classDefBy(field.definingClass).fields.single { it.toString() == field.toString() }
        if (!AccessFlags.PUBLIC.isSet(definition.accessFlags))
            throw PatchException("Reload stream: native player member is inaccessible: ${field.name}.")
    }
    return NativePlayerCore(vm.type, constructor, playable, player, wrapper, media, source, metadataOwner,
        metadata, load, quality, setQuality, state, released, castFlow, castValueFlow, castValue, castType)
}
