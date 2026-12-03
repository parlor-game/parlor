package com.parlor.networking.protocol

/**
 * Validates the CBOR structure before the serializer reads lengths or payloads.
 * Room messages use integers, strings, arrays, maps, booleans, and null.
 * Indefinite arrays and maps are part of the existing room wire format.
 */
internal class RoomFrameBounds(private val frame: ByteArray) {
    private var offset = 0

    fun requireSingleValue() {
        readValue(depth = 0)
        require(offset == frame.size)
    }

    private fun readValue(depth: Int) {
        require(depth <= MAX_DEPTH)
        val marker = readByte()
        val argument = marker and ARGUMENT_MASK
        when (marker shr ARGUMENT_BITS) {
            UNSIGNED, NEGATIVE -> {
                require(argument <= MAX_WIDE_ARGUMENT)
                if (argument > MAX_INLINE_ARGUMENT) advance(argumentBytes(argument))
            }
            BYTE_STRING, TEXT_STRING -> advance(readSize(argument))
            ARRAY -> readContainer(argument, depth, itemsPerEntry = 1)
            MAP -> readContainer(argument, depth, itemsPerEntry = 2)
            SIMPLE -> require(argument in FALSE..NULL)
            else -> throw IllegalArgumentException("Unsupported room frame value")
        }
    }

    private fun readContainer(argument: Int, depth: Int, itemsPerEntry: Int) {
        if (argument == INDEFINITE) {
            while (offset < frame.size && frame[offset] != BREAK) {
                repeat(itemsPerEntry) { readValue(depth + 1) }
            }
            require(readByte() == BREAK.toUByte().toInt())
        } else {
            val size = readSize(argument)
            require(size <= (frame.size - offset) / itemsPerEntry)
            repeat(size * itemsPerEntry) { readValue(depth + 1) }
        }
    }

    private fun readSize(argument: Int): Int {
        if (argument <= MAX_INLINE_ARGUMENT) return argument
        require(argument <= MAX_WIDE_ARGUMENT)
        var value = 0
        repeat(argumentBytes(argument)) {
            // Bound each intermediate value so an encoded size cannot overflow.
            value = (value shl BYTE_BITS) or readByte()
            require(value <= frame.size)
        }
        return value
    }

    private fun readByte(): Int {
        require(offset < frame.size)
        return frame[offset++].toUByte().toInt()
    }

    private fun advance(bytes: Int) {
        require(bytes <= frame.size - offset)
        offset += bytes
    }

    private fun argumentBytes(argument: Int): Int = 1 shl (argument - FIRST_WIDE_ARGUMENT)

    private companion object {
        const val MAX_DEPTH = 16
        const val BYTE_BITS = 8
        const val ARGUMENT_BITS = 5
        const val ARGUMENT_MASK = 0x1f
        const val MAX_INLINE_ARGUMENT = 23
        const val FIRST_WIDE_ARGUMENT = 24
        const val MAX_WIDE_ARGUMENT = 27
        const val INDEFINITE = 31
        const val BREAK: Byte = -1

        const val UNSIGNED = 0
        const val NEGATIVE = 1
        const val BYTE_STRING = 2
        const val TEXT_STRING = 3
        const val ARRAY = 4
        const val MAP = 5
        const val SIMPLE = 7
        const val FALSE = 20
        const val NULL = 22
    }
}
