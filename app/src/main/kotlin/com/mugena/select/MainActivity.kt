package com.mugena.select

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.mugena.select.ui.App
import com.mugena.select.ui.MugenATheme

/** File picker that opens already inside a given game folder (chars, stages, data). */
class OpenDefContract : ActivityResultContracts.OpenDocument() {
    var initial: Uri? = null

    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).also { intent ->
            initial?.let { intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        }
}

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private val defContract = OpenDefContract()
    private val selectContract = OpenDefContract()
    private val systemContract = OpenDefContract()
    private val stageContract = OpenDefContract()
    private var pendingIndex = -1

    private val folderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            vm.onTreePicked(uri)
        }
    }

    private val defLauncher = registerForActivityResult(defContract) { uri ->
        if (uri != null && pendingIndex >= 0) vm.addManual(uri, pendingIndex)
    }

    private val selectLauncher = registerForActivityResult(selectContract) { uri ->
        if (uri != null) vm.pickSelectDef(uri)
    }

    private val systemLauncher = registerForActivityResult(systemContract) { uri ->
        if (uri != null) vm.pickSystemDef(uri)
    }

    private val stageLauncher = registerForActivityResult(stageContract) { uri ->
        if (uri != null) vm.addStageManual(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MugenATheme {
                App(
                    vm = vm,
                    onPickFolder = { folderLauncher.launch(null) },
                    onPickSelectDef = {
                        selectContract.initial = vm.dataFolderUri()
                        selectLauncher.launch(arrayOf("*/*"))
                    },
                    onPickSystemDef = {
                        systemContract.initial = vm.dataFolderUri()
                        systemLauncher.launch(arrayOf("*/*"))
                    },
                    onPickStage = {
                        stageContract.initial = vm.stagesFolderUri()
                        stageLauncher.launch(arrayOf("*/*"))
                    },
                    onPickDef = { index ->
                        pendingIndex = index
                        defContract.initial = vm.charsFolderUri()
                        defLauncher.launch(arrayOf("*/*"))
                    },
                )
            }
        }
    }
}
