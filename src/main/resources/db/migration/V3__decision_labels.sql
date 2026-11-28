UPDATE audit_log SET decision = 'APPROVED' WHERE decision = 'PASS';
UPDATE audit_log SET decision = 'BLOCKED' WHERE decision = 'BLOCK';
