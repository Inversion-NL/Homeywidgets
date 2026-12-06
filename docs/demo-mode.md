# Demo mode v0.1

Approved requirement: users and reviewers can exercise functionality without a physical Homey or configured real webhook. Clearly label simulation. Use shared application logic with a fake transport behind an interface; inspect existing architecture before choosing implementation details.

Provide isolated fictitious connection and webhook configuration, simulated sending and responses, geofence entry/exit, battery updates when implemented, connection status, authentication outcomes, timeout and recovery. Keep demo data separate from real configuration; no real outbound webhooks, Homey actions, location transmission or credentials in demo mode. Prevent background workers from leaking demo events into production transport. Normal mode retains real permissions and security checks.

Test demo entry/exit, isolation, parity for new features, failure paths and persistence. Simulated tests do not replace real integration tests. Demo mode should be accessible to ordinary users and reviewers; document how to enter it. If Google requires real communication, provide a suitable test environment and reviewer instructions.

Status: approved design requirement, not implemented. Exact UI and implementation require inspection and user approval for architectural deviations.
