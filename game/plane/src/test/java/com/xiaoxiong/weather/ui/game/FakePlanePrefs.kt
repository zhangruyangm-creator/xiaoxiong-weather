package com.xiaoxiong.weather.ui.game

import android.content.SharedPreferences

/**
 * 覆盖 PlaneGame / 设置读写用到的 SharedPreferences 子集（String / Int / Long / remove / apply）。
 * 读取类型与存储类型不符时抛 ClassCastException（与真机 SharedPreferences 行为一致），
 * 否则最高分 Int→Long 迁移这类容错路径在测试里永远走不到。
 */
internal class FakePlanePrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any>()

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()

    private fun typeError(
        op: String,
        key: String?,
        value: Any,
    ): ClassCastException = ClassCastException("$op($key): 实际存储类型为 ${value::class.java.simpleName}")

    override fun getString(
        key: String?,
        defValue: String?,
    ): String? {
        val value = values[key] ?: return defValue
        return value as? String ?: throw typeError("getString", key, value)
    }

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(
        key: String?,
        defValues: MutableSet<String>?,
    ): MutableSet<String>? {
        val value = values[key] ?: return defValues
        return (value as? MutableSet<String>)?.toMutableSet() ?: throw typeError("getStringSet", key, value)
    }

    override fun getInt(
        key: String?,
        defValue: Int,
    ): Int {
        val value = values[key] ?: return defValue
        return value as? Int ?: throw typeError("getInt", key, value)
    }

    override fun getLong(
        key: String?,
        defValue: Long,
    ): Long {
        val value = values[key] ?: return defValue
        return value as? Long ?: throw typeError("getLong", key, value)
    }

    override fun getFloat(
        key: String?,
        defValue: Float,
    ): Float {
        val value = values[key] ?: return defValue
        return value as? Float ?: throw typeError("getFloat", key, value)
    }

    override fun getBoolean(
        key: String?,
        defValue: Boolean,
    ): Boolean {
        val value = values[key] ?: return defValue
        return value as? Boolean ?: throw typeError("getBoolean", key, value)
    }

    override fun contains(key: String?): Boolean = key != null && values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, Any?>()

        override fun putString(
            key: String?,
            value: String?,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun putStringSet(
            key: String?,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = values?.toMutableSet()
            return this
        }

        override fun putInt(
            key: String?,
            value: Int,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun putLong(
            key: String?,
            value: Long,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun putFloat(
            key: String?,
            value: Float,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun putBoolean(
            key: String?,
            value: Boolean,
        ): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null) pending[key] = null
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            pending.clear()
            values.clear()
            return this
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            pending.forEach { (key, value) ->
                if (value == null) {
                    values.remove(key)
                } else {
                    values[key] = value
                }
            }
            pending.clear()
        }
    }
}
