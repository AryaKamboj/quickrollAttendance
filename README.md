# QuickRoll - Attendance Management System

QuickRoll is a comprehensive attendance management system that helps educational institutions track student attendance efficiently. The system uses QR code scanning and location-based verification to ensure accurate attendance records.

## Features

- QR Code-based attendance tracking
- Location-based attendance verification
- Google Sign-In integration (BMU domain)
- Real-time attendance monitoring
- Student and teacher dashboards
- Attendance history and reports

## Project Structure

The project consists of two main components:
1. Android App (`app/`) - For students to mark attendance
2. Web Backend (`web/`) - For faculty to manage attendance sessions

## Setup Instructions

### Android App Setup
1. Clone the repository
2. Set up Firebase:
   - Create a new Firebase project
   - Add your Android app to the Firebase project
   - Download the `google-services.json` file and place it in the `app/app/` directory
   - Enable Google Sign-In in Firebase Authentication

3. Configure the project:
   - Update the `applicationId` in `app/app/build.gradle.kts` if needed
   - Add your Firebase configuration

4. Build and run the project

### Web Backend Setup
1. Navigate to the `web/attendance-backend` directory
2. Install dependencies:
   ```bash
   npm install
   ```
3. Configure MongoDB:
   - Create a MongoDB Atlas account
   - Create a new cluster
   - Get your connection string
   - Update the `MONGO_URI` in `server.js` with your connection string

4. Start the server:
   ```bash
   node server.js
   ```

## Requirements

### Android App
- Android Studio
- Minimum SDK: 28
- Target SDK: 35
- Google Play Services
- Firebase Account

### Web Backend
- Node.js
- MongoDB Atlas Account
- npm

## Dependencies

### Android App
- Firebase Authentication
- Firebase Analytics
- ZXing for QR Code scanning
- Volley for network requests
- Google Play Services Location

### Web Backend
- Express.js
- MongoDB
- QRCode
- CORS
- UUID

## Security

- The app uses Google Sign-In for authentication
- Only BMU domain email addresses are allowed
- Location verification ensures attendance is marked from authorized locations
- All sensitive data is stored securely in Firebase and MongoDB
- API keys and database credentials are stored securely

## Contributing

Feel free to submit issues and enhancement requests. 