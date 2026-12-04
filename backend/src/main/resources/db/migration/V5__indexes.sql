-- ============================================================
-- Phase 5: indexes for high-frequency audit / session / task queries
-- ============================================================

CREATE INDEX idx_audit_log_operation ON audit_log (operation);

CREATE INDEX idx_session_status_started ON ssh_session_record (status, started_at);
