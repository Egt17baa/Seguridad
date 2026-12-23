// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout

/**
 * 3.0, part 0 bis (task 0b.9, U-4): the control of the measure of autofill, a plain Android field that is offered to it. If
 * Android writes down no session for this one, writing none for ours proves nothing. Only two made-up letters go in it.
 */
class ControlActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val campo = EditText(this).apply {
            hint = DE_CONTROL
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_FULLSCREEN
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        }
        // Under the bars of the system it could not be touched.
        val marco = FrameLayout(this).apply { fitsSystemWindows = true }
        marco.addView(campo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(marco)
    }
}

private const val DE_CONTROL = "De control"
