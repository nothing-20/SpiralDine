package com.spiraldine.waiter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spiraldine.waiter.data.local.db.WaiterDatabaseProvider
import com.spiraldine.waiter.ui.theme.ErrorRed
import com.spiraldine.waiter.ui.theme.ErrorRedLight
import com.spiraldine.waiter.ui.theme.SpiralDineWaiterTheme
import com.spiraldine.waiter.ui.theme.TextPrimary
import com.spiraldine.waiter.ui.theme.TextSecondary
import com.spiraldine.waiter.ui.theme.WaiterNavy
import com.spiraldine.waiter.ui.theme.WaiterTeal
import java.io.File

class CrashReportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val errorType = intent.getStringExtra("error_type") ?: "Unhandled Exception"
        val errorMessage = intent.getStringExtra("error_message") ?: "Application lifecycle interrupted"
        val stackTrace = intent.getStringExtra("stack_trace")
            ?: SpiralDineWaiterApplication.getCrashLog(applicationContext)
            ?: "No stack trace available."
        val threadName = intent.getStringExtra("thread_name") ?: "main"

        try {
            setContent {
                SpiralDineWaiterTheme {
                    CrashReportScreen(
                        errorType = errorType,
                        errorMessage = errorMessage,
                        stackTrace = stackTrace,
                        threadName = threadName,
                        onCopy = {
                            copyToClipboard(errorType, errorMessage, stackTrace, threadName)
                        },
                        onClearAndLogin = {
                            clearSessionAndRestart()
                        },
                        onRestart = {
                            restartMainActivity()
                        }
                    )
                }
            }
        } catch (_: Throwable) {
            // Absolute minimal fallback if Compose fails to initialize
            val tv = android.widget.TextView(this).apply {
                setPadding(40, 60, 40, 40)
                text = "SpiralDine Waiter — Fatal Intercept\n\n$errorType: $errorMessage\n\n$stackTrace"
                setTextIsSelectable(true)
            }
            setContentView(tv)
        }
    }

    private fun copyToClipboard(errorType: String, errorMessage: String, stackTrace: String, threadName: String) {
        val fullReport = """
            SpiralDine Waiter Diagnostic Report
            Thread: $threadName
            Error: $errorType
            Message: $errorMessage
            
            Stack Trace:
            $stackTrace
        """.trimIndent()

        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText("SpiralDine Crash Diagnostics", fullReport)
        clipboard?.setPrimaryClip(clip)
        Toast.makeText(this, "Diagnostic log copied to clipboard!", Toast.LENGTH_SHORT).show()
    }

    private fun clearSessionAndRestart() {
        try {
            SpiralDineWaiterApplication.clearCrashLog(applicationContext)
            // Clear Room database files
            try {
                val db = WaiterDatabaseProvider.getDatabase(applicationContext)
                db.clearAllTables()
            } catch (_: Throwable) {}
            // Also delete DB file directly to clear corrupt schemas
            try {
                applicationContext.deleteDatabase("spiraldine_waiter.db")
            } catch (_: Throwable) {}
        } catch (_: Throwable) {}

        restartMainActivity()
    }

    private fun restartMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("is_restarted_after_crash", true)
        }
        startActivity(intent)
        finish()
    }
}

@Composable
fun CrashReportScreen(
    errorType: String,
    errorMessage: String,
    stackTrace: String,
    threadName: String,
    onCopy: () -> Unit,
    onClearAndLogin: () -> Unit,
    onRestart: () -> Unit
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(scrollState),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(ErrorRedLight, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Diagnostic Intercept",
                        tint = ErrorRed,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "SpiralDine Waiter — Diagnostic Intercept",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "An unhandled exception was intercepted to prevent the app from abruptly exiting. Details are preserved below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Error Header Card
                Surface(
                    color = ErrorRedLight,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Thread: $threadName",
                            fontWeight = FontWeight.Bold,
                            color = ErrorRed,
                            fontSize = 11.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$errorType: $errorMessage",
                            color = ErrorRed,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Scrollable & Selectable Stack Trace
                SelectionContainer {
                    Surface(
                        color = Color.Black.copy(alpha = 0.05f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                    ) {
                        Box(modifier = Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                            Text(
                                text = stackTrace,
                                color = TextPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Action Buttons
                Button(
                    onClick = onCopy,
                    colors = ButtonDefaults.buttonColors(containerColor = WaiterTeal),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy Error Details to Clipboard", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onClearAndLogin,
                    colors = ButtonDefaults.buttonColors(containerColor = WaiterNavy),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset Session & Clear Local Cache", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedButton(
                    onClick = onRestart,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Restart Application", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
