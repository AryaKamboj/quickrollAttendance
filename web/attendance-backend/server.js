const express = require('express');
const qrcode = require('qrcode');
const cors = require('cors');
const { v4: uuidv4 } = require('uuid');
const mongoose = require('mongoose'); // Import Mongoose

const app = express();
const port = 3000;

// --- MongoDB Connection ---
// TODO: Replace with your MongoDB Atlas connection string
// Format: mongodb+srv://<username>:<password>@<cluster>.mongodb.net/<database>?retryWrites=true&w=majority
const MONGO_URI = 'YOUR_MONGODB_CONNECTION_STRING_HERE';

mongoose.connect(MONGO_URI)
    .then(() => console.log('MongoDB Connected Successfully!'))
    .catch(err => {
        console.error('MongoDB Connection Error: Could not connect to MongoDB.');
        console.error(err.message);
    });

// --- Mongoose Schemas and Models ---
// Defines the structure of the documents in your 'attendancesessions' collection
const attendanceSessionSchema = new mongoose.Schema({
    sessionId: { type: String, required: true, unique: true, index: true }, // Indexed for faster lookups
    courseId: { type: String, required: true, index: true },
    startTime: { type: Date, default: Date.now },
    qrData: { type: String, required: true },
    attendees: [{ // Array of student emails
        type: String,
        // Basic email format validation (can be more robust)
        match: [/.+@.+\..+/, 'Please fill a valid email address']
    }],
    isActive: { type: Boolean, default: true, index: true } // To easily find the active session
});

// Create a Model from the Schema.
// Mongoose will create a collection named 'attendancesessions' (pluralized and lowercased)
const AttendanceSession = mongoose.model('AttendanceSession', attendanceSessionSchema);

// Middleware
app.use(cors());
app.use(express.json());
app.use(express.static('public')); // To serve your faculty frontend (index.html, script.js, style.css)

// --- API Endpoints (Modified for MongoDB) ---

app.post('/api/attendance/start', async (req, res) => {
    const { courseId } = req.body;
    if (!courseId) {
        return res.status(400).json({ message: 'Course ID is required.' });
    }

    try {
        // Optional: Deactivate any other active sessions for the same course or globally
        // await AttendanceSession.updateMany({ courseId: courseId, isActive: true }, { isActive: false });
        // Or simply deactivate all other sessions if only one global active session is allowed:
        await AttendanceSession.updateMany({ isActive: true }, { isActive: false });

        const sessionId = uuidv4();
        const qrData = `ATTENDANCE_SESSION:${sessionId}`;

        const newSession = new AttendanceSession({
            sessionId: sessionId,
            courseId: courseId,
            qrData: qrData,
            attendees: [], // Initialize with an empty array
            isActive: true
        });

        await newSession.save(); // Saves the new session to MongoDB
        console.log(`Attendance session started and saved to DB: ID=${sessionId}, Course=${courseId}`);

        qrcode.toDataURL(qrData, (err, url) => {
            if (err) {
                console.error('Error generating QR code:', err);
                // If QR generation fails after DB save, you might want to clean up the DB entry,
                // but for now, we'll just return an error.
                return res.status(500).json({ message: 'Failed to generate QR code after saving session.' });
            }
            res.json({ sessionId: sessionId, courseId: courseId, qrCodeUrl: url });
        });

    } catch (error) {
        console.error('Error starting session:', error);
        res.status(500).json({ message: 'Failed to start new session.', error: error.message });
    }
});

app.post('/api/attendance/mark', async (req, res) => {
    const { sessionId, studentEmail } = req.body;

    if (!studentEmail || !studentEmail.endsWith('@bmu.edu.in')) { // Validate BMU domain
        return res.status(400).json({ success: false, message: 'Invalid or missing BMU student email.' });
    }

    try {
        // Find the active session by sessionId
        const session = await AttendanceSession.findOne({ sessionId: sessionId, isActive: true });

        if (!session) {
            return res.status(400).json({ success: false, message: 'Active attendance session not found or invalid session ID.' });
        }

        // Check if student already in attendees array (MongoDB $addToSet could also be used for this)
        if (session.attendees.includes(studentEmail)) {
            console.log(`Attendance already marked for: Session=${sessionId}, Student=${studentEmail}`);
            return res.json({ success: true, message: 'Attendance already marked for this session.' });
        }

        // Add student to attendees array and save the document
        session.attendees.push(studentEmail);
        await session.save();

        console.log(`Attendance marked and saved to DB: Session=${sessionId}, Student=${studentEmail}`);
        res.json({ success: true, message: 'Attendance marked successfully!' });

    } catch (error) {
        console.error('Error marking attendance:', error);
        res.status(500).json({ success: false, message: 'Server error while marking attendance.', error: error.message });
    }
});

app.get('/api/attendance/attendees', async (req, res) => {
    const { sessionId } = req.query; // Expect sessionId from faculty client

    if (!sessionId) {
        // Fallback: try to find any active session if no specific sessionId is provided by client
        // This might be for an overview dashboard, but usually client should specify.
        try {
            const activeSession = await AttendanceSession.findOne({ isActive: true });
            if (!activeSession) {
                return res.status(404).json({ message: 'No active session currently.' });
            }
            return res.json({
                sessionId: activeSession.sessionId,
                courseId: activeSession.courseId,
                startTime: activeSession.startTime,
                attendees: activeSession.attendees
            });
        } catch (error) {
             console.error('Error fetching any active session:', error);
             return res.status(500).json({ message: 'Error fetching active session data.', error: error.message });
        }
    }

    // If sessionId IS provided:
    try {
        const session = await AttendanceSession.findOne({ sessionId: sessionId /*, isActive: true */ }); // Optionally check isActive status
        // For viewing attendees, we might want to see even if it's just been stopped.
        // If only active session attendees are desired, add isActive: true to the query.

        if (!session) {
            return res.status(404).json({ message: 'Session not found with the provided ID.' });
        }

        res.json({
            sessionId: session.sessionId,
            courseId: session.courseId,
            startTime: session.startTime,
            attendees: session.attendees // Already an array from Mongoose
        });
    } catch (error) {
        console.error('Error fetching attendees for session ID ' + sessionId + ':', error);
        res.status(500).json({ message: 'Error fetching session data.', error: error.message });
    }
});

app.post('/api/attendance/stop', async (req, res) => {
    const { sessionId } = req.body; // Faculty client must send the sessionId to stop

    if (!sessionId) {
        return res.status(400).json({ success: false, message: 'Session ID is required to stop a session.' });
    }

    try {
        const sessionToStop = await AttendanceSession.findOneAndUpdate(
            { sessionId: sessionId, isActive: true }, // Find an active session with this ID
            { isActive: false }, // Set it to inactive
            { new: true } // Return the updated document
        );

        if (sessionToStop) {
            console.log(`Attendance session stopped and updated in DB: ID=${sessionToStop.sessionId}`);
            res.json({ success: true, message: `Session ${sessionToStop.sessionId} stopped.` });
        } else {
            res.status(404).json({ success: false, message: 'No active session found with the given ID to stop.' });
        }
    } catch (error) {
        console.error('Error stopping session:', error);
        res.status(500).json({ success: false, message: 'Error stopping session.', error: error.message });
    }
});

// Optional: An endpoint to get all past sessions or sessions for a course for history view
app.get('/api/attendance/history', async (req, res) => {
    const { courseId } = req.query;
    try {
        const query = courseId ? { courseId: courseId } : {}; // Filter by courseId if provided
        // Find sessions, sort by startTime descending (newest first)
        const sessions = await AttendanceSession.find(query).sort({ startTime: -1 }).limit(50); // Limit for pagination
        res.json(sessions);
    } catch (error) {
        console.error('Error fetching attendance history:', error);
        res.status(500).json({ message: 'Error fetching history.', error: error.message });
    }
});


app.listen(port, () => {
    console.log(`Attendance backend listening at http://localhost:${port}`);
});