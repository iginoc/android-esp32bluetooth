package com.igino.android_esp32bluetooth

import android.Manifest
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.*

class MainActivity : AppCompatActivity() {

    private val TAG = "BLE_Connect"
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private lateinit var deviceListView: ListView
    private val devicesList = ArrayList<String>()
    private val discoveredDevices = ArrayList<BluetoothDevice>()
    private lateinit var listAdapter: ArrayAdapter<String>
    
    private var bluetoothGatt: BluetoothGatt? = null
    private var scanning = false
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var selectionLayout: View
    private lateinit var rgbLayout: View
    private lateinit var colorPreview: View
    private lateinit var seekBarR: SeekBar
    private lateinit var seekBarG: SeekBar
    private lateinit var seekBarB: SeekBar
    private lateinit var btnDisconnect: Button

    // UUID per ESP32 BLE (Adattali se diversi nel tuo sketch ESP32)
    private val SERVICE_UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
    private val CHARACTERISTIC_UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        selectionLayout = findViewById(R.id.selectionLayout)
        rgbLayout = findViewById(R.id.rgbLayout)
        deviceListView = findViewById(R.id.deviceListView)
        colorPreview = findViewById(R.id.colorPreview)
        seekBarR = findViewById(R.id.seekBarR)
        seekBarG = findViewById(R.id.seekBarG)
        seekBarB = findViewById(R.id.seekBarB)
        btnDisconnect = findViewById(R.id.btnDisconnect)

        listAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, devicesList)
        deviceListView.adapter = listAdapter

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        if (checkPermissions()) {
            startScan()
        } else {
            requestPermissions()
        }

        deviceListView.setOnItemClickListener { _, _, position, _ ->
            val device = discoveredDevices[position]
            connectToDevice(device)
        }

        setupSeekBars()

        btnDisconnect.setOnClickListener {
            disconnect()
        }
    }

    private fun setupSeekBars() {
        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateColor()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        seekBarR.setOnSeekBarChangeListener(listener)
        seekBarG.setOnSeekBarChangeListener(listener)
        seekBarB.setOnSeekBarChangeListener(listener)
    }

    private fun updateColor() {
        val r = seekBarR.progress
        val g = seekBarG.progress
        val b = seekBarB.progress
        val color = Color.rgb(r, g, b)
        colorPreview.setBackgroundColor(color)
        sendColorToESP32(r, g, b)
    }

    private fun sendColorToESP32(r: Int, g: Int, b: Int) {
        val gatt = bluetoothGatt ?: return
        val service = gatt.getService(SERVICE_UUID)
        val characteristic = service?.getCharacteristic(CHARACTERISTIC_UUID)
        
        if (characteristic != null) {
            val data = byteArrayOf(r.toByte(), g.toByte(), b.toByte())
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                gatt.writeCharacteristic(characteristic, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            }
        }
    }

    private fun checkPermissions(): Boolean {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissions() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION
            ),
            1
        )
    }

    private fun startScan() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) return

        devicesList.clear()
        discoveredDevices.clear()
        listAdapter.notifyDataSetChanged()

        val scanner = bluetoothAdapter.bluetoothLeScanner ?: return

        scanning = true
        handler.postDelayed({
            if (scanning) {
                scanning = false
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
                    scanner.stopScan(scanCallback)
                }
            }
        }, 10000)

        scanner.startScan(scanCallback)
        Toast.makeText(this, "Ricerca dispositivi...", Toast.LENGTH_SHORT).show()
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val device = result.device
            if (ActivityCompat.checkSelfPermission(this@MainActivity, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
            
            val deviceName = device.name ?: "Unknown Device"
            val entry = "$deviceName\n${device.address}"

            if (!discoveredDevices.any { it.address == device.address }) {
                discoveredDevices.add(device)
                devicesList.add(entry)
                runOnUiThread { listAdapter.notifyDataSetChanged() }
            }
        }
    }

    private fun connectToDevice(device: BluetoothDevice) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
        
        Toast.makeText(this, "Connessione a ${device.name ?: device.address}...", Toast.LENGTH_SHORT).show()
        
        if (scanning) {
            bluetoothAdapter.bluetoothLeScanner.stopScan(scanCallback)
            scanning = false
        }

        bluetoothGatt = device.connectGatt(this, false, gattCallback)
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread { Toast.makeText(this@MainActivity, "Connesso!", Toast.LENGTH_SHORT).show() }
                if (ActivityCompat.checkSelfPermission(this@MainActivity, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                    gatt.discoverServices()
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runOnUiThread { 
                    Toast.makeText(this@MainActivity, "Disconnesso", Toast.LENGTH_SHORT).show()
                    selectionLayout.visibility = View.VISIBLE
                    rgbLayout.visibility = View.GONE
                    startScan() // Riavvia la scansione
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                runOnUiThread {
                    selectionLayout.visibility = View.GONE
                    rgbLayout.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun disconnect() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            bluetoothGatt?.disconnect()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            startScan()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            bluetoothGatt?.close()
        }
    }
}
