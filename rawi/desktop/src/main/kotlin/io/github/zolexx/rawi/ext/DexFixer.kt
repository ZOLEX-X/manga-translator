package io.github.zolexx.rawi.ext

import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.googlecode.d2j.dex.Dex2jar
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Undoes one R8 trick before dex2jar sees an extension. R8 drops trivial constructors, so code does
 * `new-instance T` then calls a superclass constructor S.<init> on it. Android accepts that; the JVM
 * doesn't, and dex2jar turns it into `new S`. Each such call is pointed back at T.<init>, and T (plus any
 * class between T and S) gets a constructor that only calls its superclass, as the dropped one did.
 */
object DexFixer {
    /**
     * Converts an extension APK into a JVM jar at [jar]: fixed dex to classes, plus the APK's own files
     * (such as assets/i18n), which extensions read through their class loader as on Android.
     */
    fun toJar(apk: File, jar: File) {
        val classes = File(jar.path + ".classes")
        try {
            Dex2jar.from(fix(apk)).topoLogicalSort().dontSanitizeNames(true).skipDebug(false)
                .computeFrames(true).skipExceptions(true).to(classes.toPath())
            check(classes.length() > 0) { "Couldn't convert the extension" }
            ZipOutputStream(jar.outputStream().buffered()).use { out ->
                val seen = HashSet<String>()
                for (source in listOf(classes, apk)) ZipFile(source).use { zip ->
                    for (entry in zip.entries()) {
                        val name = entry.name
                        if (entry.isDirectory || !seen.add(name) || (source == apk && !isResource(name))) continue
                        out.putNextEntry(ZipEntry(name))
                        zip.getInputStream(entry).use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
        } finally {
            classes.delete()
        }
    }

    /** APK files that aren't code, Android-only data or signatures. */
    private fun isResource(name: String) = !name.endsWith(".dex") && name != "AndroidManifest.xml" &&
        name != "resources.arsc" && !name.startsWith("res/") && !name.startsWith("lib/") &&
        !(name.startsWith("META-INF/") && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".EC") ||
            name.endsWith(".DSA") || name == "META-INF/MANIFEST.MF"))

    /** Returns the APK's dex files, fixed, as a zip that dex2jar reads. */
    fun fix(apk: File): ByteArray {
        val container = DexFileFactory.loadDexContainer(apk, Opcodes.getDefault())
        val entries = container.dexEntryNames.sortedWith(compareBy({ it.length }, { it }))
            .map { it to container.getEntry(it)!!.dexFile }
        val classes = entries.flatMap { (_, dex) -> dex.classes }.associateBy { it.type }

        // Constructors to add (or open up), per class: descriptor -> superclass constructor to call.
        val added = HashMap<String, MutableMap<String, MethodReference>>()
        fun desc(params: List<CharSequence>) = params.joinToString("", "(", ")V")

        /** Makes sure [type] has a constructor taking [params]; false if the chain to [target] leaves the dex. */
        fun ensure(type: String, params: List<String>, target: String): Boolean {
            val cls = classes[type] ?: return false
            val sup = cls.superclass ?: return false
            if (sup != target && !ensure(sup, params, target)) return false
            val superInit = ImmutableMethodReference(sup, "<init>", params, "V")
            added.getOrPut(type) { HashMap() }.putIfAbsent(desc(params), superInit)
            return true
        }

        fun isSubclass(type: String, of: String): Boolean {
            var t: String? = classes[type]?.superclass
            while (t != null) {
                if (t == of) return true
                t = classes[t]?.superclass
            }
            return false
        }

        // Pass 1: rewrite call sites, noting which constructors are needed.
        val rewritten = HashMap<String, MutableMap<Method, ImmutableMethodImplementation>>()
        for (cls in classes.values) {
            for (method in cls.methods) {
                val impl = method.implementation ?: continue
                val pending = HashMap<Int, String>()
                var changed = false
                val out = impl.instructions.map { ins ->
                    fix(ins, pending, cls, method, impl.registerCount, ::isSubclass, ::ensure)?.also { changed = true } ?: ins
                }
                if (changed) {
                    rewritten.getOrPut(cls.type) { HashMap() }[method] =
                        ImmutableMethodImplementation(impl.registerCount, out, impl.tryBlocks, impl.debugItems)
                }
            }
        }
        if (rewritten.isEmpty()) return apk.readBytes()

        // Pass 2: write each dex back with the changes.
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { z ->
            for ((name, dex) in entries) {
                val pool = DexPool(dex.opcodes)
                for (cls in dex.classes) pool.internClass(rebuild(cls, rewritten[cls.type].orEmpty(), added[cls.type].orEmpty(), ::desc))
                val store = MemoryDataStore()
                pool.writeTo(store)
                z.putNextEntry(ZipEntry(name.substringAfterLast('/')))
                z.write(store.buffer, 0, store.size)
                z.closeEntry()
            }
        }
        return zip.toByteArray()
    }

    private fun fix(
        ins: Instruction,
        pending: MutableMap<Int, String>,
        cls: ClassDef,
        method: Method,
        registers: Int,
        isSubclass: (String, String) -> Boolean,
        ensure: (String, List<String>, String) -> Boolean,
    ): Instruction? {
        when (ins.opcode) {
            Opcode.NEW_INSTANCE -> {
                pending[(ins as OneRegisterInstruction).registerA] = ((ins as ReferenceInstruction).reference as TypeReference).type
                return null
            }
            Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16 -> {
                val move = ins as TwoRegisterInstruction
                pending[move.registerB]?.let { pending[move.registerA] = it } ?: pending.remove(move.registerA)
                return null
            }
            Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE -> Unit
            else -> return null
        }
        val ref = (ins as ReferenceInstruction).reference as MethodReference
        if (ref.name != "<init>") return null
        val receiver = if (ins is RegisterRangeInstruction) ins.startRegister else (ins as FiveRegisterInstruction).registerC
        val owner = ref.definingClass
        val params = ref.parameterTypes.map { it.toString() }
        val thisRegister = registers - method.parameters.sumOf { if (it.type == "J" || it.type == "D") 2 else 1 as Int } - 1
        val type = pending.remove(receiver)
            ?: if (method.name == "<init>" && receiver == thisRegister && cls.superclass != owner && cls.type != owner) {
                // A constructor whose super-constructor R8 dropped calls the one above it: call the direct super again.
                val sup = cls.superclass ?: return null
                if (sup != owner && (!isSubclass(sup, owner) || !ensure(sup, params, owner))) return null
                return rewrite(ins, ImmutableMethodReference(sup, "<init>", params, "V"))
            } else return null
        if (type == owner) return null
        if (!isSubclass(type, owner) || !ensure(type, params, owner)) return null
        return rewrite(ins, ImmutableMethodReference(type, "<init>", params, "V"))
    }

    private fun rewrite(ins: Instruction, target: MethodReference): Instruction {
        return if (ins is RegisterRangeInstruction) {
            ImmutableInstruction3rc(Opcode.INVOKE_DIRECT_RANGE, ins.startRegister, ins.registerCount, target)
        } else {
            val f = ins as FiveRegisterInstruction
            ImmutableInstruction35c(Opcode.INVOKE_DIRECT, f.registerCount, f.registerC, f.registerD, f.registerE, f.registerF, f.registerG, target)
        }
    }

    private fun rebuild(
        cls: ClassDef,
        impls: Map<Method, ImmutableMethodImplementation>,
        inits: Map<String, MethodReference>,
        desc: (List<CharSequence>) -> String,
    ): ClassDef {
        if (impls.isEmpty() && inits.isEmpty()) return cls
        val open = AccessFlags.PRIVATE.value or AccessFlags.PROTECTED.value
        val existing = HashSet<String>()
        val methods = cls.methods.map { m ->
            val isInit = m.name == "<init>" && desc(m.parameterTypes) in inits
            if (isInit) existing += desc(m.parameterTypes)
            val flags = if (isInit) (m.accessFlags and open.inv()) or AccessFlags.PUBLIC.value else m.accessFlags
            val impl = impls[m] ?: m.implementation
            if (impl === m.implementation && flags == m.accessFlags) m
            else ImmutableMethod(m.definingClass, m.name, m.parameters, m.returnType, flags, m.annotations, m.hiddenApiRestrictions, impl)
        }
        val made = inits.filterKeys { it !in existing }.map { (_, superInit) ->
            val params = superInit.parameterTypes.map { it.toString() }
            val count = 1 + params.sumOf { if (it == "J" || it == "D") 2 else 1 as Int }
            ImmutableMethod(
                cls.type, "<init>", params.map { ImmutableMethodParameter(it, null, null) }, "V",
                AccessFlags.PUBLIC.value or AccessFlags.CONSTRUCTOR.value or AccessFlags.SYNTHETIC.value, null, null,
                ImmutableMethodImplementation(
                    count,
                    listOf(ImmutableInstruction3rc(Opcode.INVOKE_DIRECT_RANGE, 0, count, superInit), ImmutableInstruction10x(Opcode.RETURN_VOID)),
                    null, null,
                ),
            )
        }
        return ImmutableClassDef(
            cls.type, cls.accessFlags, cls.superclass, cls.interfaces, cls.sourceFile, cls.annotations,
            cls.fields, methods + made,
        )
    }
}
