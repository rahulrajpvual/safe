package com.safepocket

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.tasks.Task

/**
 * Login screen backed by Supabase email/password auth.
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private lateinit var loginButton: Button
    private lateinit var googleLoginButton: Button
    private lateinit var skipLoginButton: Button
    private lateinit var loadingProgress: ProgressBar
    private lateinit var googleSignInClient: GoogleSignInClient

    private val googleSignInLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        handleGoogleSignInResult(task)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedLanguage(this)
        super.onCreate(savedInstanceState)

        if (SupabaseAuthManager.hasAccess(this)) {
            openMain()
            return
        }

        setContentView(R.layout.activity_login)

        emailInput = findViewById(R.id.loginEmailInput)
        passwordInput = findViewById(R.id.loginPasswordInput)
        loginButton = findViewById(R.id.loginButton)
        googleLoginButton = findViewById(R.id.googleLoginButton)
        skipLoginButton = findViewById(R.id.skipLoginButton)
        loadingProgress = findViewById(R.id.loginProgress)

        configureGoogleSignIn()

        loginButton.setOnClickListener {
            attemptLogin()
        }

        googleLoginButton.setOnClickListener {
            startGoogleLogin()
        }

        skipLoginButton.setOnClickListener {
            SupabaseAuthManager.enableSkipLogin(this)
            Toast.makeText(this, getString(R.string.login_skipped), Toast.LENGTH_SHORT).show()
            openMain()
        }
    }

    private fun configureGoogleSignIn() {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .build()
        googleSignInClient = GoogleSignIn.getClient(this, options)
    }

    private fun attemptLogin() {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()

        if (!isInputValid(email, password)) {
            Toast.makeText(this, getString(R.string.login_invalid_input), Toast.LENGTH_SHORT).show()
            return
        }

        setLoading(true)

        SupabaseAuthManager.signIn(this, email, password) { result ->
            setLoading(false)
            if (result.success) {
                Toast.makeText(this, getString(R.string.login_success), Toast.LENGTH_SHORT).show()
                openMain()
            } else {
                Toast.makeText(
                    this,
                    result.errorMessage ?: getString(R.string.login_invalid_input),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startGoogleLogin() {
        setLoading(true)
        googleSignInLauncher.launch(googleSignInClient.signInIntent)
    }

    private fun handleGoogleSignInResult(task: Task<GoogleSignInAccount>) {
        try {
            val account = task.getResult(ApiException::class.java)
            val email = account.email.orEmpty()
            if (email.isBlank()) {
                setLoading(false)
                Toast.makeText(this, getString(R.string.login_google_missing_email), Toast.LENGTH_LONG).show()
                return
            }

            SupabaseAuthManager.saveGoogleSession(
                context = this,
                email = email,
                googleAccountId = account.id ?: email
            )
            setLoading(false)
            Toast.makeText(this, getString(R.string.login_google_success), Toast.LENGTH_SHORT).show()
            openMain()
        } catch (_: ApiException) {
            setLoading(false)
            Toast.makeText(this, getString(R.string.login_google_failed), Toast.LENGTH_LONG).show()
        }
    }

    private fun isInputValid(email: String, password: String): Boolean {
        return email.contains("@") && password.length >= 6
    }

    private fun setLoading(loading: Boolean) {
        loginButton.isEnabled = !loading
        googleLoginButton.isEnabled = !loading
        skipLoginButton.isEnabled = !loading
        loginButton.text = if (loading) getString(R.string.login_loading) else getString(R.string.login_button)
        loadingProgress.visibility = if (loading) View.VISIBLE else View.GONE
    }

    private fun openMain() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
