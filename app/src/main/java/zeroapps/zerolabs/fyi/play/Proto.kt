package zeroapps.zerolabs.fyi.play

import java.io.ByteArrayOutputStream

/** Writes the few protocol buffer messages that the Play requests need. */
internal class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun bytes(): ByteArray = out.toByteArray()

    private fun varint(value: Long) {
        var rest = value
        while (rest and 0x7FL.inv() != 0L) {
            out.write((rest.toInt() and 0x7F) or 0x80)
            rest = rest ushr 7
        }
        out.write(rest.toInt())
    }

    private fun tag(field: Int, wireType: Int) = varint((field.toLong() shl 3) or wireType.toLong())

    fun number(field: Int, value: Long) = apply {
        tag(field, 0)
        varint(value)
    }

    fun number(field: Int, value: Int) = number(field, value.toLong())
    fun flag(field: Int, value: Boolean) = number(field, if (value) 1L else 0L)
    fun text(field: Int, value: String) = data(field, value.toByteArray(Charsets.UTF_8))
    fun texts(field: Int, values: Iterable<String>) = apply { for (value in values) text(field, value) }
    fun message(field: Int, message: ProtoWriter) = data(field, message.bytes())

    fun data(field: Int, value: ByteArray) = apply {
        tag(field, 2)
        varint(value.size.toLong())
        out.write(value)
    }
}

class ProtoException(message: String) : java.io.IOException(message)

/**
 * A protocol buffer message as a list of fields. It needs no message definitions, so fields that nobody documented,
 * such as the owned items in a library reply, are readable too.
 */
internal class ProtoMessage(data: ByteArray) {
    private class Field(val number: Int, val value: Long, val data: ByteArray?)

    private val fields = ArrayList<Field>()

    init {
        val reader = Reader(data)
        while (!reader.atEnd) {
            val tag = reader.varint()
            val number = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> fields += Field(number, reader.varint(), null)
                1 -> fields += Field(number, reader.fixed(8), null)
                2 -> fields += Field(number, 0, reader.take(reader.varint()))
                5 -> fields += Field(number, reader.fixed(4), null)
                3 -> reader.skipGroup(number)
                else -> throw ProtoException("Unknown field type in the Play reply")
            }
        }
    }

    private class Reader(private val data: ByteArray) {
        private var position = 0
        val atEnd get() = position >= data.size

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                if (atEnd) throw ProtoException("The Play reply ends too early")
                val byte = data[position++].toInt()
                result = result or ((byte and 0x7F).toLong() shl shift)
                if (byte and 0x80 == 0) return result
                shift += 7
            }
            throw ProtoException("Bad number in the Play reply")
        }

        fun take(length: Long): ByteArray {
            if (length < 0 || length > data.size - position) throw ProtoException("The Play reply ends too early")
            val end = position + length.toInt()
            return data.copyOfRange(position, end).also { position = end }
        }

        fun fixed(size: Int): Long {
            var result = 0L
            take(size.toLong()).forEachIndexed { index, byte ->
                result = result or ((byte.toLong() and 0xFF) shl (8 * index))
            }
            return result
        }

        /** Old group fields, for example image sizes: nothing here needs them. */
        fun skipGroup(number: Int) {
            while (true) {
                val tag = varint()
                val inner = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> varint()
                    1 -> take(8)
                    2 -> take(varint())
                    3 -> skipGroup(inner)
                    4 -> if (inner == number) return else throw ProtoException("Bad group in the Play reply")
                    5 -> take(4)
                    else -> throw ProtoException("Unknown field type in the Play reply")
                }
            }
        }
    }

    fun number(field: Int): Long = fields.lastOrNull { it.number == field }?.value ?: 0L
    fun flag(field: Int): Boolean = number(field) != 0L
    fun data(field: Int): ByteArray? = fields.lastOrNull { it.number == field }?.data
    fun text(field: Int): String = data(field)?.toString(Charsets.UTF_8).orEmpty()
    fun texts(field: Int): List<String> =
        fields.filter { it.number == field }.mapNotNull { it.data }.map { it.toString(Charsets.UTF_8) }
    fun message(field: Int): ProtoMessage? = data(field)?.let { ProtoMessage(it) }
    fun messages(field: Int): List<ProtoMessage> =
        fields.filter { it.number == field }.mapNotNull { it.data }.map { ProtoMessage(it) }
}
