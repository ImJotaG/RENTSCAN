package com.imjotag.rentscan

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.imjotag.rentscan.ui.MainScreen
import com.imjotag.rentscan.ui.RentScanTheme
import com.imjotag.rentscan.ui.ScanViewModel

class MainActivity : ComponentActivity() {

    private val vm: ScanViewModel by viewModels()

    private val btPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.loadPaired() }

    override fun onResume() {
        super.onResume()
        vm.checkUpdate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            vm.loadPaired()
        }
        setContent { RentScanTheme { MainScreen(vm) } }
    }
}
