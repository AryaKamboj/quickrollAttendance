package com.example.p2;

// All your existing imports...
import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager; // <-- ADD THIS IMPORT
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
// import android.provider.Settings; // <-- Optional: For GPS settings dialog
// import androidx.appcompat.app.AlertDialog; // <-- Optional: For GPS settings dialog
import android.util.Log;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";
    private TextView textViewWelcome;
    private Button buttonScanQR;
    private SharedPreferences sharedPreferences;
    private FusedLocationProviderClient fusedLocationClient;
    private RequestQueue requestQueue;

    // --- CONFIGURATION ---
    private static final String TARGET_WIFI_SSID = "Staff"; // Make sure this is EXACT
    private static final double CLASS_LATITUDE = 28.123456;
    private static final double CLASS_LONGITUDE = 77.123456;
    private static final float ALLOWED_RADIUS_METERS = 5000000.0f;  // yaha se location ka sort krna pdega
    private static final String BACKEND_MARK_URL = "http://10.5.4.87:3000/api/attendance/mark";
    // --- END CONFIGURATION ---

    // Location permission request code is no longer strictly needed with ActivityResultLauncher
    // private static final int LOCATION_PERMISSION_REQUEST_CODE = 101;

    private ActivityResultLauncher<String[]> locationPermissionRequestLauncher;
    private String scannedSessionId = null;

    // ActivityResultLauncher for QR Code Scanner
    private final ActivityResultLauncher<ScanOptions> qrCodeLauncher = registerForActivityResult(new ScanContract(),
            result -> {
                if (result.getContents() == null) {
                    Toast.makeText(this, "Scan Cancelled", Toast.LENGTH_LONG).show();
                } else {
                    handleScanResult(result.getContents()); // KEEP THIS
                }
            });


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        textViewWelcome = findViewById(R.id.textViewWelcome);
        buttonScanQR = findViewById(R.id.buttonScanQR);
        sharedPreferences = getSharedPreferences(LoginActivity.PREFS_NAME, Context.MODE_PRIVATE);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        requestQueue = Volley.newRequestQueue(this);

        String studentEmail = sharedPreferences.getString(LoginActivity.KEY_EMAIL, null);
        if (studentEmail == null) {
            logout();
            return;
        }
        textViewWelcome.setText("Welcome, " + studentEmail + "!");

        // Setup location permission launcher - CALL THIS IN ONCREATE
        setupLocationPermissionLauncher(); // MODIFIED METHOD - KEEP THIS CALL

        buttonScanQR.setOnClickListener(v -> startQrScan());
    }

    // --- QR SCANNING AND INITIAL HANDLING ---
    private void startQrScan() {
        ScanOptions options = new ScanOptions();
        options.setPrompt("Scan the QR code displayed by the faculty");
        options.setBeepEnabled(true);
        options.setOrientationLocked(false);
        options.setCaptureActivity(CaptureActivityPortrait.class);
        qrCodeLauncher.launch(options);
    }

    // MODIFIED - This method now starts the permission check chain
    private void handleScanResult(String scanData) {
        Log.d(TAG, "Scan Result: " + scanData);
        if (scanData != null && scanData.startsWith("ATTENDANCE_SESSION:")) {
            this.scannedSessionId = scanData.substring("ATTENDANCE_SESSION:".length()); // Store class member
            if (!this.scannedSessionId.isEmpty()) {
                // START THE CHECKS FROM LOCATION PERMISSION
                checkLocationPermissionFirstAndProceed(this.scannedSessionId);
            } else {
                Toast.makeText(this, "Invalid QR Code Data (empty session ID)", Toast.LENGTH_LONG).show();
                this.scannedSessionId = null;
            }
        } else {
            Toast.makeText(this, "Invalid Attendance QR Code", Toast.LENGTH_LONG).show();
            this.scannedSessionId = null;
        }
    }

    // --- PERMISSION AND PRE-CHECKS FLOW ---

    // NEW METHOD - To be called from handleScanResult
    private void checkLocationPermissionFirstAndProceed(String sessionId) {
        // this.scannedSessionId is already set by handleScanResult before calling this.
        Log.d(TAG, "checkLocationPermissionFirstAndProceed for session: " + sessionId);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Log.d(TAG, "Location permission already granted. Proceeding to check GPS services.");
            ensureLocationServicesEnabledAndContinue(sessionId);
        } else {
            Log.d(TAG, "Requesting location permissions...");
            locationPermissionRequestLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            });
        }
    }

    // MODIFIED - This is your ActivityResultLauncher for location permissions
    private void setupLocationPermissionLauncher() {
        locationPermissionRequestLauncher =
                registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    Boolean fineLocationGranted = result.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false);
                    Boolean coarseLocationGranted = result.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false);

                    // Crucial: use this.scannedSessionId here as it was set before launching the permission request
                    if (this.scannedSessionId == null) {
                        Log.e(TAG, "scannedSessionId is null in permission callback. Aborting.");
                        Toast.makeText(this, "Session error after permission. Please try again.", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    if (Boolean.TRUE.equals(fineLocationGranted)) { // Use Boolean.TRUE.equals for safety
                        Log.d(TAG,"Fine location permission granted by user.");
                        ensureLocationServicesEnabledAndContinue(this.scannedSessionId);
                    } else if (Boolean.TRUE.equals(coarseLocationGranted)) {
                        Log.d(TAG,"Coarse location permission granted by user.");
                        Toast.makeText(this, "Approximate location granted. Attendance check will proceed.", Toast.LENGTH_LONG).show();
                        ensureLocationServicesEnabledAndContinue(this.scannedSessionId);
                    } else {
                        Log.d(TAG,"Location permission denied by user.");
                        Toast.makeText(this, "Location permission is required to mark attendance.", Toast.LENGTH_LONG).show();
                        this.scannedSessionId = null; // Reset
                    }
                });
    }

    // NEW METHOD - To check if GPS is enabled
    private void ensureLocationServicesEnabledAndContinue(String sessionId) {
        Log.d(TAG, "ensureLocationServicesEnabledAndContinue for session: " + sessionId);
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean gpsEnabled = false;
        boolean networkEnabled = false;

        try {
            gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch(Exception ex) {
            Log.e(TAG, "Error checking GPS provider state", ex);
        }

        try {
            networkEnabled = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch(Exception ex) {
            Log.e(TAG, "Error checking Network provider state", ex);
        }

        if(!gpsEnabled && !networkEnabled) {
            Toast.makeText(this, "Please enable Location Services (GPS) from settings.", Toast.LENGTH_LONG).show();
            Log.d(TAG, "Location services (GPS or Network) are disabled.");
            // Consider prompting to open settings:
            // new AlertDialog.Builder(this)
            //     .setMessage("Location Services are not enabled. Please enable them in settings to continue.")
            //     .setPositiveButton("Settings", (dialog, which) ->
            //         startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
            //     .setNegativeButton("Cancel", (dialog, which) -> {
            //         this.scannedSessionId = null; // Reset if user cancels
            //      })
            //     .show();
            this.scannedSessionId = null; // Reset if GPS is off
            return;
        }

        Log.d(TAG, "Location services appear to be enabled. Proceeding with full checks.");
        performFullAttendanceChecks(sessionId);
    }


    // --- CORE ATTENDANCE CHECKS ---

    // RENAMED/MODIFIED - This now performs WiFi and then actual location check
    private void performFullAttendanceChecks(String sessionId) {
        Log.d(TAG, "performFullAttendanceChecks for session: " + sessionId);
        // 1. Check WiFi Connection
        if (!isCorrectWifiConnected()) { // This method still needs careful logging
            Toast.makeText(this, "Error: Not connected to " + TARGET_WIFI_SSID + " or cannot verify SSID.", Toast.LENGTH_LONG).show();
            // Detailed message if SSID is <unknown ssid> might be helpful if it still occurs
            // String currentSsid = getCurrentSsidForDebug(); // You could make a helper for this
            // if ("<unknown ssid>".equals(currentSsid)) {
            //     Toast.makeText(this, "Could not get Wi-Fi name. Ensure Location is ON and permission granted.", Toast.LENGTH_LONG).show();
            // }
            this.scannedSessionId = null;
            return;
        }
        Log.d(TAG, "WiFi Check Passed.");

        // 2. Get Current Location and Verify Proximity (Location permission & GPS state already handled)
        getCurrentLocationAndVerify(sessionId);
    }

    // EXISTING METHOD - Keep your detailed logging here for SSID check
    private boolean isCorrectWifiConnected() {
        Log.d(TAG, "Checking WiFi connection...");
        ConnectivityManager connManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo networkInfo = connManager.getActiveNetworkInfo();

        if (networkInfo != null && networkInfo.isConnected()) {
            Log.d(TAG, "Network is connected. Type: " + networkInfo.getTypeName());
            if (networkInfo.getType() == ConnectivityManager.TYPE_WIFI) {
                Log.d(TAG, "Connection type is WiFi.");
                WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wifiManager == null) {
                    Log.e(TAG, "WifiManager is null!");
                    return false;
                }
                WifiInfo wifiInfo = wifiManager.getConnectionInfo();
                if (wifiInfo == null) {
                    Log.e(TAG, "WifiInfo is null!");
                    return false;
                }

                String currentSSID = wifiInfo.getSSID();
                Log.d(TAG, "Raw SSID from WifiInfo: " + currentSSID);

                if (currentSSID != null) {
                    // Handle "<unknown ssid>" specifically as a failure case after trying to clean
                    if ("<unknown ssid>".equals(currentSSID)) {
                        Log.w(TAG, "SSID is <unknown ssid>. This usually means location permission/services are needed or off.");
                        return false; // Explicitly fail if it's unknown
                    }

                    String cleanedSSID = currentSSID.replace("\"", "");
                    Log.d(TAG, "Cleaned Current WiFi SSID: '" + cleanedSSID + "' (Length: " + cleanedSSID.length() + ")");
                    Log.d(TAG, "Target WiFi SSID: '" + TARGET_WIFI_SSID + "' (Length: " + TARGET_WIFI_SSID.length() + ")");

                    boolean match = TARGET_WIFI_SSID.equalsIgnoreCase(cleanedSSID);
                    Log.d(TAG, "SSID Match Result: " + match);
                    return match;
                } else {
                    Log.d(TAG, "currentSSID from WifiInfo is null.");
                }
            } else {
                Log.d(TAG, "Not connected via WiFi. Connected via: " + networkInfo.getTypeName());
            }
        } else {
            Log.d(TAG, "No active network connection or networkInfo is null.");
        }
        return false;
    }

    // EXISTING METHOD - This gets the actual location coordinates
    @SuppressLint("MissingPermission")
    private void getCurrentLocationAndVerify(String sessionId) {
        Log.d(TAG, "getCurrentLocationAndVerify for session: " + sessionId);
        // We assume permissions and GPS state are fine by the time this is called.
        fusedLocationClient.getLastLocation()
                .addOnSuccessListener(this, location -> {
                    if (location != null) {
                        Log.d(TAG, "Location obtained: Lat=" + location.getLatitude() + ", Lon=" + location.getLongitude());
                        verifyLocationProximity(location, sessionId);
                    } else {
                        Log.w(TAG, "FusedLocationProvider getLastLocation returned null. Ensure GPS has a fix.");
                        Toast.makeText(this, "Could not get current location. Please ensure GPS has a clear view of the sky and try again.", Toast.LENGTH_LONG).show();
                        this.scannedSessionId = null;
                    }
                })
                .addOnFailureListener(this, e -> {
                    Log.e(TAG, "Error getting location", e);
                    Toast.makeText(this, "Error getting location: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    this.scannedSessionId = null;
                });
    }

    // EXISTING METHOD - This checks distance
    private void verifyLocationProximity(Location currentLocation, String sessionId) {
        // ... (your existing code for distance calculation) ...
        Log.d(TAG, "verifyLocationProximity for session: " + sessionId);
        float[] distanceResults = new float[1];
        Location.distanceBetween(
                CLASS_LATITUDE, CLASS_LONGITUDE,
                currentLocation.getLatitude(), currentLocation.getLongitude(),
                distanceResults
        );
        float distanceInMeters = distanceResults[0];
        Log.d(TAG, "Distance from class: " + distanceInMeters + " meters");

        if (distanceInMeters <= ALLOWED_RADIUS_METERS) {
            Log.d(TAG, "Location Proximity Check Passed.");
            sendAttendanceToServer(sessionId);
        } else {
            Log.d(TAG, "Location Proximity Check Failed. Outside radius.");
            Toast.makeText(this, "Error: You are not within the class radius ("
                    + String.format("%.1f", distanceInMeters) + "m away). Allowed: "
                    + ALLOWED_RADIUS_METERS + "m", Toast.LENGTH_LONG).show();
            this.scannedSessionId = null;
        }
    }

    // EXISTING METHOD - This sends data to the server
    private void sendAttendanceToServer(String sessionId) {
        // ... (your existing code for sending to server) ...
        Log.d(TAG, "sendAttendanceToServer for session: " + sessionId);
        String studentEmail = sharedPreferences.getString(LoginActivity.KEY_EMAIL, null);
        if (studentEmail == null) {
            Toast.makeText(this, "Error: Student email not found.", Toast.LENGTH_SHORT).show();
            this.scannedSessionId = null;
            return;
        }
        JSONObject requestBody = new JSONObject();
        try {
            requestBody.put("sessionId", sessionId);
            requestBody.put("studentEmail", studentEmail);
        } catch (JSONException e) {
            Log.e(TAG, "Error creating JSON request", e);
            Toast.makeText(this, "Error creating attendance request.", Toast.LENGTH_SHORT).show();
            this.scannedSessionId = null;
            return;
        }
        Log.d(TAG, "Sending attendance mark request: " + requestBody.toString());
        JsonObjectRequest jsonObjectRequest = new JsonObjectRequest(Request.Method.POST, BACKEND_MARK_URL, requestBody,
                response -> {
                    try {
                        boolean success = response.getBoolean("success");
                        String message = response.getString("message");
                        Log.d(TAG, "Server response: " + response.toString());
                        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
                    } catch (JSONException e) {
                        Log.e(TAG, "Error parsing server success response", e);
                        Toast.makeText(MainActivity.this, "Attendance marked (response parsing error).", Toast.LENGTH_LONG).show();
                    }
                },
                error -> {
                    String errorMessage = "Error marking attendance.";
                    if (error.networkResponse != null && error.networkResponse.data != null) {
                        try {
                            String responseBody = new String(error.networkResponse.data, "utf-8");
                            JSONObject data = new JSONObject(responseBody);
                            errorMessage = data.optString("message", errorMessage);
                        } catch (Exception e) {
                            Log.e(TAG, "Error parsing server error response body", e);
                        }
                    } else if (error.getMessage() != null){
                        errorMessage = error.getMessage();
                    }
                    Log.e(TAG, "Server error response: " + errorMessage, error);
                    Toast.makeText(MainActivity.this, "Server Error: " + errorMessage, Toast.LENGTH_LONG).show();
                }
        );
        requestQueue.add(jsonObjectRequest);
        this.scannedSessionId = null; // Clear after attempting to send
    }

    // --- UTILITY AND LIFECYCLE ---
    private void logout() {
        // ... (your existing logout code) ...
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.remove(LoginActivity.KEY_EMAIL);
        editor.apply();
        Intent intent = new Intent(MainActivity.this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    // Inner class for Portrait QR Scan Activity
    public static class CaptureActivityPortrait extends com.journeyapps.barcodescanner.CaptureActivity {
        // This class remains empty.
    }

    // DELETE THE OLD `checkLocationAndProceed` method as its logic is now integrated elsewhere.
    // DELETE THE OLD `checkConditionsAndMarkAttendance` method as it's been replaced by `performFullAttendanceChecks`.

}