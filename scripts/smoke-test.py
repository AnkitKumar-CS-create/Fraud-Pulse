#!/usr/bin/env python3
"""Exercise a running FraudPulse instance with synthetic transactions."""
import json
import os
import time
import uuid
from datetime import datetime, timezone
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen


BASE = os.environ.get("FRAUDPULSE_URL", "http://localhost:8080").rstrip("/")
TOKEN = os.environ.get("ADMIN_TOKEN", "local-dev-admin-token")


def request(path, payload=None, token=None, status=200):
    headers = {}
    if token is not None:
        headers["X-Admin-Token"] = token
    if payload is not None:
        headers["Content-Type"] = "application/json"
    call = Request(BASE + path, headers=headers,
                   data=None if payload is None else json.dumps(payload).encode())
    try:
        response = urlopen(call, timeout=15)
    except HTTPError as error:
        response = error
    with response:
        body = response.read().decode()
        if response.code != status:
            raise AssertionError(f"{path}: expected {status}, got {response.code}: {body}")
        return json.loads(body) if "json" in response.headers.get("Content-Type", "") else body


def submit(account, merchant, amount, location):
    prefix = {"merch_999": "shop", "merch_001": "flag"}[merchant]
    payload = {
        "transactionId": f"demo-{prefix}-{uuid.uuid4().hex[:12]}",
        "accountId": account,
        "amount": amount,
        "currency": "USD",
        "merchantId": merchant,
        "merchantName": "Synthetic merchant",
        "location": location,
        "timestamp": datetime.now(timezone.utc).isoformat(),
    }
    request("/api/v1/transactions", payload, status=202)
    return payload


def wait_for_decision(transaction_id):
    deadline = time.monotonic() + 20
    path = "/api/v1/transactions/" + transaction_id
    while time.monotonic() < deadline:
        try:
            return request(path)
        except AssertionError as error:
            if "got 404:" not in str(error):
                raise
        time.sleep(0.2)
    raise AssertionError(f"Decision never appeared for {transaction_id}")


def main():
    clean = submit("demo-clean", "merch_999", 85.75, "United States")
    review = submit("demo-review", "merch_001", 215.50, "United States")
    blocked = []
    for index in range(11):
        payload = submit("acc_010", "merch_001", 1300 + 125 * index, "Iran")
        wait_for_decision(payload["transactionId"])
        blocked.append(payload)
    for payload, expected in [(clean, "APPROVED"), (review, "REVIEW"), (blocked[-1], "BLOCKED")]:
        decision = wait_for_decision(payload["transactionId"])
        assert decision["decision"] == expected, decision
        print(f"{expected:8} {decision['riskScore']:3}  {payload['transactionId']}")

    query = urlencode({"transactionId": blocked[-1]["transactionId"], "decision": "BLOCKED"})
    result = request("/api/v1/transactions?" + query)
    assert len(result["items"]) == 1
    assert set(result["items"][0]["reasons"]) == {
        "BLACKLISTED_MERCHANT", "AMOUNT_EXCEEDED", "HIGH_RISK_LOCATION", "HIGH_VELOCITY"
    }
    request("/api/v1/transactions", blocked[-1], status=202)
    assert wait_for_decision(blocked[-1]["transactionId"])["decision"] == "BLOCKED"
    assert len(request("/api/v1/transactions?" + query)["items"]) == 1

    case = "/api/v1/admin/cases/" + review["transactionId"]
    request(case, status=401)
    assert request(case, token=TOKEN)["status"] == "OPEN"
    resolution = {"disposition": "APPROVED", "note": "Synthetic payment reviewed."}
    assert request(case + "/resolution", resolution, TOKEN)["status"] == "RESOLVED"
    assert request(case + "/resolution", resolution, TOKEN)["disposition"] == "APPROVED"
    request(case + "/resolution", {"disposition": "BLOCKED", "note": "Conflicting action"}, TOKEN, 409)
    request("/api/v1/transactions?size=200", status=400)
    assert request("/v3/api-docs")["info"]["title"] == "FraudPulse API"
    assert "Risk operations" in request("/dashboard.html")
    print("Search, rule explanations, duplicate handling, case resolution, OpenAPI, and dashboard route passed.")


if __name__ == "__main__":
    main()
