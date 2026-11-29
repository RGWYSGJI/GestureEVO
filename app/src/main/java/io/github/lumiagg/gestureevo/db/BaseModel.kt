package io.github.lumiagg.gestureevo.db

import androidx.room.PrimaryKey
import io.github.lumiagg.gestureevo.utils.PinyinUtils
import io.github.lumiagg.gestureevo.utils.fullKeyToDoubleKey
import io.github.lumiagg.gestureevo.utils.fullKeyToT9

open class BaseModel {
    @PrimaryKey(autoGenerate = true)
    var id: Int = 0

    var state: Int = 0
    var isRemove: Boolean = false

    var name: String = ""
        set(value) {
            pinyinFK = PinyinUtils.getPinyinParse(value)
            val initials = PinyinUtils.getPinyinFP(value)
            initialsFK = if (initials.length > 1) initials else ""

            pinyinDK = fullKeyToDoubleKey(pinyinFK)
            initialsDK = fullKeyToDoubleKey(initialsFK)
            pinyinT9 = fullKeyToT9(pinyinFK)
            initialsT9 = fullKeyToT9(initialsFK)

            field = value
        }

    var pinyinFK: String = ""
    var initialsFK: String = ""
    var pinyinDK: String = ""
    var initialsDK: String = ""
    var pinyinT9: String = ""
    var initialsT9: String = ""

    fun getState(flag: Int): Boolean = state and flag == flag

    fun setState(flag: Int, isTrue: Boolean) {
        state = if (isTrue) state or flag else state and flag.inv()
    }

    fun reverseState(flag: Int) {
        state = state xor flag
    }
}
