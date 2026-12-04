package com.example.remoteops.ssh;

import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialEncryptionService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.ManagedHost;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.session.SessionContext;
import org.apache.sshd.common.util.io.input.NoCloseInputStream;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Establishes authenticated SSH sessions using Apache MINA SSHD.
 * Each session owns a dedicated SshClient instance so host-key verification
 * can be scoped to a single credential (TOFU: first fingerprint is accepted
 * and stored, later connections must match).
 */
@Service
public class SshConnectionService {

    private final CredentialEncryptionService encryption;
    private final long connectTimeoutMs;
    private final long authTimeoutMs;

    public SshConnectionService(CredentialEncryptionService encryption,
                                @Value("${security.ssh.connect-timeout-ms}") long connectTimeoutMs,
                                @Value("${security.ssh.auth-timeout-ms}") long authTimeoutMs) {
        this.encryption = encryption;
        this.connectTimeoutMs = connectTimeoutMs;
        this.authTimeoutMs = authTimeoutMs;
    }

    /**
     * Opens an authenticated session. The caller owns the handle and must close it.
     */
    public SshHandle open(ManagedHost host, HostCredential credential) {
        final String[] observedFingerprint = new String[1];
        SshClient client = SshClient.setUpDefaultClient();
        client.setServerKeyVerifier((ServerKeyVerifier) (session, remoteAddress, serverKey) -> {
            observedFingerprint[0] = KeyUtils.getFingerPrint(serverKey);
            String expected = credential.getHostFingerprint();
            return expected == null || expected.isBlank() || expected.equals(observedFingerprint[0]);
        });

        try {
            client.start();
            ClientSession session = client.connect(credential.getUsername(), host.getHostname(), host.getPort())
                    .verify(connectTimeoutMs, TimeUnit.MILLISECONDS).getSession();
            try {
                applyAuthentication(session, credential);
                session.auth().verify(authTimeoutMs, TimeUnit.MILLISECONDS);
            } catch (Exception ex) {
                session.close();
                throw ex;
            }
            return new SshHandle(client, session, observedFingerprint[0]);
        } catch (IOException ex) {
            client.stop();
            throw new BusinessException(502, "SSH 连接失败：" + ex.getMessage());
        } catch (BusinessException ex) {
            client.stop();
            throw ex;
        } catch (Exception ex) {
            client.stop();
            throw new BusinessException(502, "SSH 认证失败：" + ex.getMessage());
        }
    }

    /**
     * Authenticates and runs a single probe command. Does not persist anything;
     * the caller decides whether to store the observed fingerprint.
     */
    public ConnectionTestResult test(ManagedHost host, HostCredential credential) {
        long start = System.currentTimeMillis();
        SshHandle handle = null;
        try {
            handle = open(host, credential);
            String os = handle.session().executeRemoteCommand("uname -s 2>/dev/null || ver").trim();
            String hostname = handle.session().executeRemoteCommand("hostname 2>/dev/null").trim();
            return new ConnectionTestResult(true, System.currentTimeMillis() - start,
                    os.isEmpty() ? "UNKNOWN" : normalizeOs(os), hostname, handle.fingerprint());
        } catch (Exception ex) {
            String message = ex instanceof BusinessException ? ex.getMessage() : ex.getMessage();
            return new ConnectionTestResult(false, System.currentTimeMillis() - start, null, message, null);
        } finally {
            if (handle != null) {
                handle.close();
            }
        }
    }

    private void applyAuthentication(ClientSession session, HostCredential credential) throws Exception {
        String secret = encryption.decrypt(credential.getSecretCipher());
        if ("KEY".equalsIgnoreCase(credential.getAuthType())) {
            String passphrase = encryption.decrypt(credential.getPassphraseCipher());
            SessionContext context = session;
            Iterable<KeyPair> loaded = SecurityUtils.loadKeyPairIdentities(
                    context, null,
                    new NoCloseInputStream(new ByteArrayInputStream(secret.getBytes(StandardCharsets.UTF_8))),
                    passphrase == null ? null : org.apache.sshd.common.config.keys.FilePasswordProvider.of(passphrase));
            List<KeyPair> keys = new ArrayList<>();
            loaded.forEach(keys::add);
            if (keys.isEmpty()) {
                throw new IOException("No valid private key found in credential");
            }
            keys.forEach(session::addPublicKeyIdentity);
        } else {
            session.addPasswordIdentity(secret);
        }
    }

    private static String normalizeOs(String os) {
        String upper = os.toUpperCase();
        if (upper.contains("LINUX")) return "LINUX";
        if (upper.contains("DARWIN")) return "UNKNOWN";
        if (upper.contains("CYGWIN") || upper.contains("MINGW") || upper.contains("WIN")) return "WINDOWS";
        return "UNKNOWN";
    }

    /** A session plus the client that owns it; close releases both. */
    public static final class SshHandle implements AutoCloseable {
        private final SshClient client;
        private final ClientSession session;
        private final String fingerprint;

        SshHandle(SshClient client, ClientSession session, String fingerprint) {
            this.client = client;
            this.session = session;
            this.fingerprint = fingerprint;
        }

        public ClientSession session() {
            return session;
        }

        public String fingerprint() {
            return fingerprint;
        }

        @Override
        public void close() {
            try {
                session.close();
            } catch (IOException ignored) {
                // best effort
            }
            try {
                client.stop();
            } catch (Exception ignored) {
                // best effort
            }
        }
    }

    public record ConnectionTestResult(boolean success, long elapsedMs, String osType,
                                       String detail, String fingerprint) {
    }
}
