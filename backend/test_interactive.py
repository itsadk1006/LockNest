"""
LockNest Recovery Backend - Interactive End-to-End Test & Verification Suite
=============================================================================
This interactive CLI script allows you to test every aspect of the LockNest
email OTP recovery system in real-time, including:
  1. Backend health & Resend API configuration check
  2. Live email OTP dispatch via Resend
  3. OTP verification & email registration
  4. Forgot PIN OTP dispatch & recovery authorization token issuance
  5. Atomic recovery token consumption & replay attack prevention
  6. Rate limiting and 60-second cooldown enforcement

Usage:
  python test_interactive.py [BASE_URL]
  (Default BASE_URL is http://127.0.0.1:5000)
"""

import sys
import time
import requests

DEFAULT_BASE_URL = "http://127.0.0.1:5000"


def print_header(title: str):
    print("\n" + "=" * 70)
    print(f"  {title.upper()}")
    print("=" * 70)


def check_health(base_url: str) -> bool:
    print_header("Step 1: Backend Health & Status Probe")
    url = f"{base_url}/api/v1/auth/health"
    try:
        res = requests.get(url, timeout=5)
        print(f"[*] GET {url} -> Status: {res.status_code}")
        data = res.json()
        print(f"[+] Service: {data.get('service')}")
        print(f"[+] Status: {data.get('status')}")
        print(f"[+] Resend Provider Configured: {data.get('emailProviderConfigured')}")

        if not data.get("emailProviderConfigured"):
            print("\n[!] WARNING: RESEND_API_KEY is not configured in backend/.env!")
            print("    Live email sending will fail until you provide a valid Resend API key.")
            return False
        return True
    except Exception as e:
        print(f"[-] ERROR: Failed to connect to backend at {base_url}: {e}")
        print("    Ensure the backend is running via: python app.py")
        return False


def test_registration_flow(base_url: str):
    print_header("Step 2: Recovery Email Registration & OTP Verification")
    email = input("Enter email address to test registration: ").strip()
    if not email or "@" not in email:
        print("[-] Invalid email address format.")
        return

    # 1. Register email (pending state)
    print(f"\n[*] 1. Registering {email} on backend...")
    reg_res = requests.post(
        f"{base_url}/api/v1/recovery/register",
        json={"email": email, "deviceId": "interactive-cli-device-1"},
    )
    print(f"[*] Response ({reg_res.status_code}): {reg_res.text}")

    # 2. Check initial verification status
    status_res = requests.get(f"{base_url}/api/v1/recovery/status?email={email}")
    print(f"[*] Status before OTP: {status_res.json()}")

    # 3. Request OTP
    print(f"\n[*] 2. Requesting REGISTRATION OTP via Resend for {email}...")
    send_res = requests.post(
        f"{base_url}/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "REGISTRATION", "deviceId": "interactive-cli-device-1"},
    )
    print(f"[*] Response ({send_res.status_code}): {send_res.text}")

    if send_res.status_code != 200:
        print("[-] Failed to send OTP email. Check backend logs and Resend credentials.")
        return

    send_data = send_res.json()
    session_token = send_data.get("sessionToken")
    print(f"[+] OTP email dispatched successfully! Session token: {session_token}")
    print("[*] Please check your inbox (and spam folder) for the 6-digit LockNest code.")

    # 4. Verify OTP
    otp = input("\nEnter the 6-digit code received in email: ").strip()
    verify_res = requests.post(
        f"{base_url}/api/v1/recovery/otp/verify",
        json={"email": email, "otp": otp, "sessionToken": session_token},
    )
    print(f"[*] Verification Response ({verify_res.status_code}): {verify_res.text}")

    if verify_res.status_code == 200:
        print(f"[SUCCESS] Email {email} is now VERIFIED on the backend!")
        status_after = requests.get(f"{base_url}/api/v1/recovery/status?email={email}")
        print(f"[+] Status after OTP: {status_after.json()}")
    else:
        print("[-] OTP Verification failed.")


def test_forgot_pin_flow(base_url: str):
    print_header("Step 3: Forgot PIN Recovery & Atomic Authorization")
    email = input("Enter your VERIFIED recovery email address: ").strip()
    if not email:
        return

    # Check status first
    status_res = requests.get(f"{base_url}/api/v1/recovery/status?email={email}")
    if status_res.status_code != 200 or not status_res.json().get("isVerified"):
        print(f"[-] Email {email} is not yet verified! Recovery cannot proceed.")
        print("    Please run Step 2 (Registration Flow) first.")
        return

    print(f"[+] Verified email confirmed: {email}")

    # 1. Request Forgot PIN OTP
    print("\n[*] 1. Requesting Forgot PIN OTP...")
    send_res = requests.post(
        f"{base_url}/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "PIN_RECOVERY", "deviceId": "interactive-cli-device-1"},
    )
    print(f"[*] Response ({send_res.status_code}): {send_res.text}")

    if send_res.status_code != 200:
        print("[-] Failed to dispatch Forgot PIN OTP.")
        return

    session_token = send_res.json().get("sessionToken")
    print(f"[+] Recovery OTP dispatched! Session token: {session_token}")

    # 2. Enter OTP
    otp = input("\nEnter the 6-digit recovery code from your email: ").strip()
    verify_res = requests.post(
        f"{base_url}/api/v1/recovery/otp/verify",
        json={"email": email, "otp": otp, "sessionToken": session_token},
    )
    print(f"[*] Response ({verify_res.status_code}): {verify_res.text}")

    if verify_res.status_code != 200:
        print("[-] Recovery OTP verification failed.")
        return

    verify_data = verify_res.json()
    recovery_token = verify_data.get("recoveryToken")
    print(f"\n[+] SUCCESS! Backend issued single-use recovery authorization token:")
    print(f"    recoveryToken = {recovery_token}")
    print(f"    expiresInSeconds = {verify_data.get('expiresInSeconds')}")

    # 3. Simulate Android saving new Master PIN & consuming token
    print("\n[*] 3. Simulating Android client updating Master PIN & consuming token...")
    complete_res = requests.post(
        f"{base_url}/api/v1/recovery/complete",
        json={"recoveryToken": recovery_token, "deviceId": "interactive-cli-device-1"},
    )
    print(f"[*] Response ({complete_res.status_code}): {complete_res.text}")

    if complete_res.status_code == 200:
        print("[SUCCESS] Recovery token successfully consumed! Master PIN reset authorized.")
    else:
        print("[-] Failed to complete recovery.")
        return

    # 4. Replay attack verification
    print("\n[*] 4. Testing Replay Protection: Submitting the consumed token a second time...")
    replay_res = requests.post(
        f"{base_url}/api/v1/recovery/complete",
        json={"recoveryToken": recovery_token, "deviceId": "interactive-cli-device-1"},
    )
    print(f"[*] Replay Response ({replay_res.status_code}): {replay_res.text}")
    if replay_res.status_code in (400, 401):
        print("[SECURITY VERIFIED] Replay attack successfully blocked! Token cannot be reused.")
    else:
        print("[-] ERROR: Replay attack was not properly blocked!")


def test_cooldown_and_rate_limiting(base_url: str):
    print_header("Step 4: Rate Limiting & 60-Second Cooldown Verification")
    email = "ratetest@example.com"

    # Register email so PIN recovery doesn't 404
    requests.post(f"{base_url}/api/v1/recovery/register", json={"email": email})

    print(f"[*] Dispatch 1 to {email}...")
    res1 = requests.post(f"{base_url}/api/v1/recovery/otp/send", json={"email": email, "purpose": "REGISTRATION"})
    print(f"[*] Dispatch 1 status: {res1.status_code}")

    print("\n[*] Immediate Dispatch 2 (attempting to violate 60s cooldown)...")
    res2 = requests.post(f"{base_url}/api/v1/recovery/otp/send", json={"email": email, "purpose": "REGISTRATION"})
    print(f"[*] Dispatch 2 status: {res2.status_code}")
    print(f"[*] Dispatch 2 response: {res2.text}")

    if res2.status_code == 429:
        print("[SECURITY VERIFIED] 60-second cooldown successfully enforced (HTTP 429)!")
    else:
        print(f"[-] WARNING: Expected 429, got {res2.status_code}")


def main():
    base_url = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_BASE_URL
    print("\n=======================================================")
    print("   LOCKNEST RECOVERY BACKEND - INTERACTIVE TEST HARNESS")
    print("=======================================================")
    print(f"Target Base URL: {base_url}")

    while True:
        print("\nSelect an action:")
        print("  1) Check Backend Health & Resend Provider Status")
        print("  2) Test Email Registration & Real OTP Delivery")
        print("  3) Test Forgot PIN Flow & Atomic Token Consumption")
        print("  4) Test 60-Second Cooldown & Rate Limiting")
        print("  5) Run Automated Pytest Suite (15 Automated Tests)")
        print("  q) Quit")

        choice = input("\nChoice [1-5, q]: ").strip().lower()

        if choice == "1":
            check_health(base_url)
        elif choice == "2":
            test_registration_flow(base_url)
        elif choice == "3":
            test_forgot_pin_flow(base_url)
        elif choice == "4":
            test_cooldown_and_rate_limiting(base_url)
        elif choice == "5":
            import subprocess
            subprocess.run(["python", "-m", "pytest", "tests", "-v"])
        elif choice == "q":
            print("\nExiting LockNest interactive test harness.")
            break
        else:
            print("Invalid selection.")


if __name__ == "__main__":
    main()
