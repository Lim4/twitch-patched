package dev.twitchpatches.patches.twitch.reload

import app.morphe.patcher.patch.BytecodePatchContext
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import dev.twitchpatches.patches.twitch.shared.*

internal const val NATIVE_FRAGMENT = "Ltv/twitch/android/feature/theatre/vertical/VerticalTheatreFragment;"
internal const val NATIVE_HOST = "Ldev/twitchpatches/extension/reload/NativeReloadHost;"
internal const val NATIVE_OWNER = "Ldev/twitchpatches/extension/reload/NativeReloadOwner;"
internal const val NATIVE_ACTION = "Ldev/twitchpatches/extension/reload/NativeReloadAction;"
internal const val NATIVE_BRIDGE = "Ldev/twitchpatches/extension/reload/NativeReloadBridge;"

internal data class NativeReloadPlayerHooks(
    val ownerType: String, val playerGetter: Method, val controlsGetter: Method,
    val playable: FieldReference, val player: FieldReference, val wrapper: FieldReference,
    val media: FieldReference, val source: FieldReference, val metadataOwner: FieldReference,
    val metadata: FieldReference, val load: Method, val quality: Method, val setQuality: Method,
    val state: Method, val released: Method, val flowFactory: MethodReference,
    val flowSetter: Method, val flowType: String, val castFlow: FieldReference,
    val castValueFlow: FieldReference, val castValue: MethodReference, val castType: String,
)

internal fun BytecodePatchContext.resolveNativeReloadPlayer(ui: NativeReloadUiHooks): NativeReloadPlayerHooks {
    val core = resolveNativePlayerCore()
    val vm = classDefBy(core.ownerType)
    val fragment = classDefBy(NATIVE_FRAGMENT)
    val playerGetter = fragment.methods.filter { it.isInstance(emptyList(), vm.type) }
        .uniqueHook("native fragment player getter")
    val controlsGetter = fragment.methods.filter { it.isInstance(emptyList(), ui.callbackOwner.type) }
        .uniqueHook("native fragment controls getter")
    val flowFactory = core.constructor.references().filterIsInstance<MethodReference>().filter {
        it.returnType.startsWith("L") && it.parameterTypes == listOf("Ljava/lang/Object;") &&
            classDefByOrNull(it.returnType)?.methods?.any { method -> method.name == "getValue" && method.parameterTypes.isEmpty() } == true
    }.distinctBy { it.toString() }.uniqueHook("native mutable preference flow factory")
    val flowSetter = classDefBy(flowFactory.returnType).methods.filter {
        it.isInstance(listOf("Ljava/lang/Object;", "Ljava/lang/Object;"), "Z") &&
            it.code().any { instruction -> instruction.opcode == Opcode.MONITOR_ENTER }
    }.uniqueHook("native mutable preference flow setter")
    return NativeReloadPlayerHooks(core.ownerType, playerGetter, controlsGetter, core.playable, core.player,
        core.wrapper, core.media, core.source, core.metadataOwner, core.metadata, core.load, core.quality,
        core.setQuality, core.state, core.released, flowFactory, flowSetter, flowFactory.returnType,
        core.castFlow, core.castValueFlow, core.castValue, core.castType)
}
