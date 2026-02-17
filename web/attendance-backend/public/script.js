const startSessionBtn = document.getElementById('startSessionBtn');
const stopSessionBtn = document.getElementById('stopSessionBtn');
const courseIdInput = document.getElementById('courseId');
const sessionInfoDiv = document.getElementById('sessionInfo');
const qrCodeImg = document.getElementById('qrCodeImg');
const currentCourseIdSpan = document.getElementById('currentCourseId');
const currentSessionIdSpan = document.getElementById('currentSessionId');
const attendeeList = document.getElementById('attendeeList');
const attendeeCountSpan = document.getElementById('attendeeCount');
const messageArea = document.getElementById('messageArea');
const downloadAttendeesBtn = document.getElementById('downloadAttendeesBtn');

const BACKEND_URL = 'http://localhost:3000';

let currentSessionId = null;
let attendeesPollInterval = null;

// --- HELPER FUNCTION TO PARSE NAME FROM EMAIL ---
function parseNameFromEmail(email) {
    if (!email || !email.includes('@') || !email.includes('.')) {
        return { firstName: 'Unknown', lastName: 'User', fullName: 'Unknown User' };
    }

    const emailPrefix = email.substring(0, email.indexOf('@'));
    const parts = emailPrefix.split('.');

    if (parts.length > 0) {
        const firstName = parts[0].charAt(0).toUpperCase() + parts[0].slice(1);
        let lastName = '';
        let fullName = firstName;

        // Try to identify a plausible last name from the second part,
        // if it exists and doesn't look like a batch/year identifier.
        if (parts.length >= 2) {
            // Heuristic: If the second part contains numbers or is short and mixed case,
            // it might not be a last name. You can make this regex more specific.
            // This example checks if it's NOT purely alphabetic.
            // A more robust check might be to see if it contains any digits.
            const potentialLastName = parts[1];
            const looksLikeIdentifier = /\d/.test(potentialLastName) || (potentialLastName.length > 0 && potentialLastName !== potentialLastName.toLowerCase() && potentialLastName !== potentialLastName.toUpperCase() && potentialLastName.length < 5); // Crude check for mixed case short strings

            if (!looksLikeIdentifier && /^[a-zA-Z]+$/.test(potentialLastName)) { // If it's purely alphabetic, consider it a last name
                lastName = potentialLastName.charAt(0).toUpperCase() + potentialLastName.slice(1);
                fullName = `${firstName} ${lastName}`;
            } else {
                // If the second part looks like an identifier, or if there are more than 2 parts,
                // we assume no "last name" in the traditional sense from the email.
                // For example, "john.doe.2023cs@..." -> FullName: John Doe
                // For "john.2023cs@..." -> FullName: John
                // The previous logic already takes care of parts.length >= 2 for first.last
                // So, if parts.length >= 2 and parts[1] is not a typical name, lastName remains empty.
            }
        }
         // If there were more than two parts (e.g. firstname.middlename.lastname.batch)
         // and you have a specific rule (e.g. last name is always the one before the batch code),
         // you'd need more complex logic here.
         // For now, this handles firstname.lastname... and firstname.identifier...

        return {
            firstName: firstName,
            lastName: lastName, // Might be empty
            fullName: fullName
        };
    }
    return { firstName: 'Unknown', lastName: 'User', fullName: 'Unknown User' };
}



function showMessage(message, isError = false) {
    messageArea.textContent = message;
    messageArea.className = isError ? 'message-error' : 'message-success';
    setTimeout(() => {
        messageArea.textContent = '';
        messageArea.className = '';
    }, 5000);
}

async function startSession() {
    const courseId = courseIdInput.value.trim();
    if (!courseId) {
        showMessage('Please enter a Course ID.', true);
        return;
    }

    try {
        const response = await fetch(`${BACKEND_URL}/api/attendance/start`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ courseId }),
        });

        if (!response.ok) {
            let errorMsg = `Failed to start session. Status: ${response.status}`;
            try {
                const errorData = await response.json();
                errorMsg = errorData.message || errorMsg;
            } catch (e) {
                errorMsg = response.statusText || errorMsg;
            }
            throw new Error(errorMsg);
        }

        const data = await response.json();
        currentSessionId = data.sessionId;
        qrCodeImg.src = data.qrCodeUrl;
        currentCourseIdSpan.textContent = data.courseId;
        currentSessionIdSpan.textContent = data.sessionId.substring(0, 8) + '...';
        attendeeList.innerHTML = '';
        attendeeCountSpan.textContent = '0';

        sessionInfoDiv.classList.remove('hidden');
        startSessionBtn.disabled = true;
        stopSessionBtn.disabled = false;
        courseIdInput.disabled = true;
        if (downloadAttendeesBtn) downloadAttendeesBtn.classList.remove('hidden');

        showMessage(`Session ${data.sessionId} started for ${data.courseId}.`);
        pollAttendees();

    } catch (error) {
        console.error('Error starting session:', error);
        showMessage(`Error: ${error.message}`, true);
        sessionInfoDiv.classList.add('hidden');
        startSessionBtn.disabled = false;
        stopSessionBtn.disabled = true;
        courseIdInput.disabled = false;
        if (downloadAttendeesBtn) downloadAttendeesBtn.classList.add('hidden');
    }
}

async function stopSession() {
    if (!currentSessionId) {
        console.log("stopSession called but currentSessionId is null or undefined.");
        return;
    }
    console.log("Attempting to stop session with ID:", currentSessionId);

    try {
        const response = await fetch(`${BACKEND_URL}/api/attendance/stop`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sessionId: currentSessionId })
        });

        let data;
        if (response.headers.get("content-type")?.includes("application/json")) {
            data = await response.json();
        } else {
            const textData = await response.text();
            console.error("Stop session response was not JSON:", textData);
            if (!response.ok) throw new Error(textData || 'Failed to stop session, non-JSON response.');
            data = { message: textData || "Operation successful (non-JSON response)." };
        }

        if (!response.ok) {
            throw new Error(data.message || 'Failed to stop session.');
        }
        showMessage(data.message || 'Session stopped successfully.');
        resetUI();
    } catch(error) {
        console.error('Error stopping session:', error);
        showMessage(`Error: ${error.message}`, true);
        resetUI();
    }
}

function resetUI() {
    if (attendeesPollInterval) {
        clearInterval(attendeesPollInterval);
        attendeesPollInterval = null;
    }
    currentSessionId = null;
    sessionInfoDiv.classList.add('hidden');
    qrCodeImg.src = '';
    attendeeList.innerHTML = '';
    attendeeCountSpan.textContent = '0';
    startSessionBtn.disabled = false;
    stopSessionBtn.disabled = true;
    courseIdInput.disabled = false;
    if (downloadAttendeesBtn) downloadAttendeesBtn.classList.add('hidden');
}

async function fetchAttendees() {
    if (!currentSessionId) return;

    try {
        const response = await fetch(`${BACKEND_URL}/api/attendance/attendees?sessionId=${currentSessionId}`);
        if (!response.ok) {
             if (response.status === 404) {
                 console.log("Session not found on backend (fetchAttendees), stopping polling.");
                 resetUI();
                 showMessage('Session ended or not found by polling.', true);
             } else {
                let errorMsg = `Failed to fetch attendees. Status: ${response.status}`;
                try {
                    const errorData = await response.json();
                    errorMsg = errorData.message || errorMsg;
                } catch(e) { errorMsg = response.statusText || errorMsg; }
                console.error(`Error fetching attendees: ${errorMsg}`);
                throw new Error(errorMsg);
             }
             return;
        }

        const data = await response.json();
        if (data.sessionId === currentSessionId) {
            attendeeList.innerHTML = '';
            if (data.attendees && data.attendees.length > 0) {
                data.attendees.forEach(email => {
                    const student = parseNameFromEmail(email); // Parse name
                    const li = document.createElement('li');
                    li.dataset.email = email; // Store raw email
                    // Display Name and Email
                    li.innerHTML = `<strong>${student.fullName}</strong> <span style="font-size: 0.9em; color: #555;">(${email})</span>`;
                    attendeeList.appendChild(li);
                });
            } else {
                const li = document.createElement('li');
                li.textContent = "No attendees yet.";
                li.style.fontStyle = "italic";
                attendeeList.appendChild(li);
            }
            attendeeCountSpan.textContent = data.attendees ? data.attendees.length : 0;
        } else {
            console.warn("Frontend/Backend Session ID Mismatch in fetchAttendees!");
        }
    } catch (error) {
        console.error('Catch block error in fetchAttendees:', error);
    }
}

function pollAttendees() {
    if (attendeesPollInterval) clearInterval(attendeesPollInterval);
    fetchAttendees();
    attendeesPollInterval = setInterval(fetchAttendees, 5000);
}

function downloadAttendeesAsExcel() {
    if (!currentSessionId) {
        showMessage('No active session data to download.', true);
        return;
    }
    if (!attendeeList.children.length || (attendeeList.children.length === 1 && attendeeList.children[0].textContent === "No attendees yet.")) {
        showMessage('No attendees to download for the current session.', true);
        return;
    }

    const courseId = currentCourseIdSpan.textContent;
    const sessionDate = new Date().toLocaleDateString('en-CA'); // YYYY-MM-DD
    const sessionTime = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', hour12: false}).replace(':','');

    const dataForExcel = [
        ["Attendance Report"],
        [],
        ["Date:", sessionDate, "Course ID:", courseId],
        ["Session ID (Partial):", currentSessionIdSpan.textContent, "Total Attendees:", attendeeCountSpan.textContent],
        [],
        ["Full Name", "Student Email"], // Updated Headers
    ];

    const attendeesData = [];
    for (let i = 0; i < attendeeList.children.length; i++) {
        const li = attendeeList.children[i];
        const email = li.dataset.email; // Get email from data attribute
        if (email && li.textContent !== "No attendees yet.") { // Ensure email is present
            const student = parseNameFromEmail(email);
            attendeesData.push([student.fullName, email]); // Add full name and email
        }
    }

    const finalData = dataForExcel.concat(attendeesData);

    if (typeof XLSX === 'undefined') {
        showMessage('Excel library (XLSX) not loaded. Cannot download.', true);
        console.error('XLSX library is not defined. Make sure it is included in your HTML.');
        return;
    }

    try {
        const wb = XLSX.utils.book_new();
        const ws = XLSX.utils.aoa_to_sheet(finalData);

        // Dynamic column width setting (basic)
        const colWidths = finalData.reduce((widths, row) => {
            row.forEach((cell, i) => {
                const cellLength = cell ? String(cell).length : 10;
                widths[i] = Math.max(widths[i] || 10, cellLength + 2); // +2 for padding
            });
            return widths;
        }, []).map(wch => ({ wch }));
        ws['!cols'] = colWidths;

        XLSX.utils.book_append_sheet(wb, ws, "Attendance");
        const fileName = `Attendance_${courseId.replace(/\s+/g, '_')}_${sessionDate}_${sessionTime}.xlsx`;
        XLSX.writeFile(wb, fileName);
        showMessage('Attendance report downloaded!', false);
    } catch (excelError) {
        console.error('Error generating Excel file:', excelError);
        showMessage('Error generating Excel file. See console for details.', true);
    }
}

// Event Listeners (added null checks for robustness, though elements should exist)
if(startSessionBtn) startSessionBtn.addEventListener('click', startSession);
if(stopSessionBtn) stopSessionBtn.addEventListener('click', stopSession);
if(downloadAttendeesBtn) downloadAttendeesBtn.addEventListener('click', downloadAttendeesAsExcel);