package com.dhst.autostep

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.util.DataManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {
    
    private lateinit var etUsername: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var btnLogin: MaterialButton
    private lateinit var progressBar: android.widget.ProgressBar
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        
        // 初始化 DataManager
        DataManager.init(this)
        
        // 检查是否已登录
        if (DataManager.isLoggedIn()) {
            gotoMainActivity()
            return
        }
        
        initViews()
    }
    
    private fun initViews() {
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        progressBar = findViewById(R.id.progressBar)
        
        // 恢复上次登录的账号和密码（默认记住）
        val lastAccount = DataManager.getLastAccount()
        if (!lastAccount.isNullOrEmpty()) {
            etUsername.setText(lastAccount)
            
            // 恢复密码
            val lastPassword = DataManager.getLastPassword()
            if (!lastPassword.isNullOrEmpty()) {
                etPassword.setText(lastPassword)
            }
        }
        
        btnLogin.setOnClickListener {
            val username = etUsername.text.toString().trim()
            val password = etPassword.text.toString().trim()
            
            if (username.isEmpty()) {
                etUsername.error = "请输入用户名"
                etUsername.requestFocus()
                return@setOnClickListener
            }
            
            if (password.isEmpty()) {
                etPassword.error = "请输入密码"
                etPassword.requestFocus()
                return@setOnClickListener
            }
            
            // 默认记住账号和密码
            DataManager.saveRememberAccount(true, username, password)
            
            login(username, password)
        }
    }
    
    private fun login(username: String, password: String) {
        setLoading(true)
        
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    ApiClient.login(username, password)
                }
                
                setLoading(false)
                
                if (result.code == 1 && result.data != null) {
                    // 登录成功，保存 token 和用户信息
                    DataManager.saveLoginInfo(
                        token = result.data.token,
                        username = result.data.name,
                        avatar = result.data.avatar ?: ""
                    )
                    
                    Toast.makeText(this@LoginActivity, "登录成功", Toast.LENGTH_SHORT).show()
                    gotoMainActivity()
                } else {
                    Toast.makeText(this@LoginActivity, result.msg ?: "登录失败", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                setLoading(false)
                Toast.makeText(this@LoginActivity, "登录失败：${e.message}", Toast.LENGTH_SHORT).show()
                e.printStackTrace()
            }
        }
    }
    
    private fun setLoading(loading: Boolean) {
        progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        btnLogin.isEnabled = !loading
        btnLogin.text = if (loading) "登录中..." else "登录"
    }
    
    private fun gotoMainActivity() {
        lifecycleScope.launch {
            try {
                DataManager.awaitTasks()
            } catch (e: java.util.concurrent.ExecutionException) {
                android.util.Log.e("LoginActivity", "任务数据库初始化失败", e)
                Toast.makeText(this@LoginActivity, "无法读取本地记录，请检查存储空间后重试", Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }
            openMain()
        }
    }

    private fun openMain() {
        val intent = Intent(this, MainActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
    
    /**
     * 登出
     */
    fun logout() {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ApiClient.logout()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                // 清除本地登录信息
                DataManager.clearLoginInfo()
                
                // 跳转到登录页
                val intent = Intent(this@LoginActivity, LoginActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            }
        }
    }
}
