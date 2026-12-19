/*
 * SPDX-FileCopyrightText: 2026 Kaleaon
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.util

import android.content.SharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunGuideHelperTest {
    private val pendingKey = "first_run_guide_pending"

    @Test
    fun `fresh install seeds pending flag and consumes it once`() {
        val prefs = InMemorySharedPreferences()

        FirstRunGuideHelper.seedIfFirstRun(prefs, pendingKey, isFirstRun = true)

        assertTrue(FirstRunGuideHelper.consumePending(prefs, pendingKey))
        assertFalse(FirstRunGuideHelper.consumePending(prefs, pendingKey))
    }

    @Test
    fun `upgrade never seeds pending flag`() {
        val prefs = InMemorySharedPreferences()

        FirstRunGuideHelper.seedIfFirstRun(prefs, pendingKey, isFirstRun = false)

        assertFalse(FirstRunGuideHelper.consumePending(prefs, pendingKey))
    }

    @Test
    fun `consumePending returns false when never seeded`() {
        val prefs = InMemorySharedPreferences()

        assertFalse(FirstRunGuideHelper.consumePending(prefs, pendingKey))
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = data[key] as? MutableSet<String> ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val updates = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply {
                if (key != null) updates[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                if (key != null) updates[key] = values
            }

            override fun putInt(key: String?, value: Int) = apply {
                if (key != null) updates[key] = value
            }

            override fun putLong(key: String?, value: Long) = apply {
                if (key != null) updates[key] = value
            }

            override fun putFloat(key: String?, value: Float) = apply {
                if (key != null) updates[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean) = apply {
                if (key != null) updates[key] = value
            }

            override fun remove(key: String?) = apply {
                if (key != null) updates[key] = null
            }

            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                updates.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
