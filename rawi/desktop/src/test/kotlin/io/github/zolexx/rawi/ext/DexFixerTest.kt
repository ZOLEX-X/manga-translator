package io.github.zolexx.rawi.ext

import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.jupiter.api.Assertions.assertEquals

/** The R8 pattern DexFixer undoes, built by hand: dex2jar alone turns both calls into broken bytecode. */
class DexFixerTest {
    private val public = AccessFlags.PUBLIC.value
    private val ctor = AccessFlags.PUBLIC.value or AccessFlags.CONSTRUCTOR.value

    private fun init(owner: String) = ImmutableMethodReference(owner, "<init>", emptyList(), "V")

    private fun method(cls: String, name: String, ret: String, flags: Int, regs: Int, vararg code: Instruction) =
        ImmutableMethod(cls, name, emptyList(), ret, flags, null, null, ImmutableMethodImplementation(regs, code.toList(), null, null))

    private fun cls(type: String, sup: String, flags: Int, vararg methods: ImmutableMethod) =
        ImmutableClassDef(type, flags, sup, null, null, null, null, methods.toList())

    @Test
    fun `dropped constructors are restored`() {
        val base = cls(
            "LBase;", "Ljava/lang/Object;", public or AccessFlags.ABSTRACT.value,
            method("LBase;", "<init>", "V", ctor, 1, ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, init("Ljava/lang/Object;")), ImmutableInstruction10x(Opcode.RETURN_VOID)),
        )
        // Child's own constructor was dropped; Maker calls Base's on a new Child.
        val child = cls("LChild;", "LBase;", public)
        val middle = cls("LMiddle;", "LBase;", public)
        // Grand's constructor skips Middle's (dropped) and calls Base's.
        val grand = cls(
            "LGrand;", "LMiddle;", public,
            method("LGrand;", "<init>", "V", ctor, 1, ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, init("LBase;")), ImmutableInstruction10x(Opcode.RETURN_VOID)),
        )
        fun make(name: String, type: String, target: String) = method(
            "LMaker;", name, "Ljava/lang/Object;", public or AccessFlags.STATIC.value, 1,
            ImmutableInstruction21c(Opcode.NEW_INSTANCE, 0, ImmutableTypeReference(type)),
            ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0, init(target)),
            ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
        )
        val maker = cls("LMaker;", "Ljava/lang/Object;", public, make("child", "LChild;", "LBase;"), make("grand", "LGrand;", "LGrand;"))

        val dir = Files.createTempDirectory("dexfixer").toFile()
        val apk = File(dir, "test.apk")
        val store = MemoryDataStore()
        DexPool.writeTo(store, ImmutableDexFile(Opcodes.getDefault(), listOf(base, child, middle, grand, maker)))
        ZipOutputStream(apk.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("classes.dex"))
            z.write(store.buffer, 0, store.size)
            z.closeEntry()
            z.putNextEntry(ZipEntry("assets/i18n/messages_en.properties"))
            z.write("hello=Hello".toByteArray())
            z.closeEntry()
        }
        val jar = File(dir, "test.jar")
        DexFixer.toJar(apk, jar)

        URLClassLoader(arrayOf(jar.toURI().toURL()), null).use { loader ->
            val makerClass = loader.loadClass("Maker")
            assertEquals("Child", makerClass.getMethod("child").invoke(null).javaClass.name)
            assertEquals("Grand", makerClass.getMethod("grand").invoke(null).javaClass.name)
            assertEquals("hello=Hello", loader.getResourceAsStream("assets/i18n/messages_en.properties")!!.reader().readText())
        }
    }
}
