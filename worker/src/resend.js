/**
 * Transactional Email Dispatcher via Resend API
 */

const RESEND_API_URL = "https://api.resend.com/emails";
const DEFAULT_SENDER = "LockNest Security <onboarding@resend.dev>";

/**
 * Sends a 6-digit OTP recovery code via Resend.
 *
 * @param {object} params
 * @param {string} params.toEmail Recipient email address
 * @param {string} params.otp 6-digit OTP code
 * @param {string} params.resendApiKey Resend API Key (Worker secret)
 * @param {string} [params.senderEmail] Configurable sender address
 * @returns {Promise<object>} Resend API response
 */
async function sendOtpEmail({ toEmail, otp, resendApiKey, senderEmail = DEFAULT_SENDER }) {
  if (!toEmail || typeof toEmail !== "string") {
    throw new Error("Recipient email is required.");
  }
  if (!otp || !/^\d{6}$/.test(otp)) {
    throw new Error("Valid 6-digit OTP is required.");
  }

  // Graceful test/mock mode if no Resend API key is configured
  if (!resendApiKey || resendApiKey.startsWith("mock_") || resendApiKey === "test-resend-key") {
    console.warn(`[LockNest Resend] Mock email dispatched to ${toEmail} with code ${otp}`);
    return {
      id: "mock_resend_" + Date.now(),
      mocked: true,
      to: toEmail
    };
  }

  const subject = "Your LockNest Master PIN Verification Code";
  const htmlContent = `
    <!DOCTYPE html>
    <html>
    <head>
      <meta charset="utf-8">
      <style>
        body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #0b0f19; color: #f3f4f6; margin: 0; padding: 30px; }
        .card { max-width: 480px; margin: 0 auto; background: #131b2e; border: 1px solid #1f2d4d; border-radius: 16px; padding: 32px; text-align: center; }
        .logo { font-size: 22px; font-weight: 700; color: #3b82f6; letter-spacing: 1px; margin-bottom: 8px; }
        .subtitle { font-size: 14px; color: #9ca3af; margin-bottom: 28px; }
        .otp-box { background: #1c2744; border: 2px dashed #3b82f6; border-radius: 12px; padding: 20px; font-size: 36px; font-weight: 800; letter-spacing: 10px; color: #60a5fa; margin: 24px 0; font-family: monospace; }
        .warning { font-size: 13px; color: #f59e0b; margin-top: 20px; line-height: 1.5; }
        .footer { font-size: 12px; color: #6b7280; margin-top: 32px; border-top: 1px solid #1f2d4d; padding-top: 16px; }
      </style>
    </head>
    <body>
      <div class="card">
        <div class="logo">LOCKNEST SECURITY</div>
        <div class="subtitle">Master PIN Recovery Authorization</div>
        <p style="font-size: 15px; color: #e5e7eb;">Use the 6-digit verification code below to authorize changing your Master PIN:</p>
        <div class="otp-box">${otp}</div>
        <p class="warning">
          <strong>This code expires in 5 minutes.</strong><br>
          Never share this code with anyone. LockNest will never ask for your recovery code.
        </p>
        <div class="footer">
          If you did not initiate this request, someone may be attempting to access your device. Your account remains protected.
        </div>
      </div>
    </body>
    </html>
  `;

  const payload = {
    from: senderEmail || DEFAULT_SENDER,
    to: [toEmail],
    subject: subject,
    html: htmlContent
  };

  const response = await fetch(RESEND_API_URL, {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${resendApiKey}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify(payload)
  });

  if (!response.ok) {
    const errorText = await response.text();
    throw new Error(`Resend email delivery failed (${response.status}): ${errorText}`);
  }

  return await response.json();
}

module.exports = {
  sendOtpEmail,
  DEFAULT_SENDER
};
