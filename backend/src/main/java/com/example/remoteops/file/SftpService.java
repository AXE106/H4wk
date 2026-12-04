package com.example.remoteops.file;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.file.dto.FileDtos;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.host.ManagedHost;
import com.example.remoteops.ssh.SshConnectionService;
import com.example.remoteops.ssh.SshConnectionService.SshHandle;
import lombok.RequiredArgsConstructor;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;
import org.apache.sshd.sftp.client.SftpClient.Attributes;
import org.apache.sshd.sftp.client.SftpClient.DirEntry;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 基于 SFTP 的远程文件管理。所有路径必须为绝对路径（以 / 开头），
 * 拒绝包含 ".." 的路径，防止路径穿越。
 */
@Service
@RequiredArgsConstructor
public class SftpService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final long MAX_TEXT_BYTES = 512 * 1024; // 文本文件预览上限 512KB

    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;
    private final AuditService auditService;

    public FileDtos.DirectoryListing list(Long hostId, Long credentialId, String path) {
        String dir = normalizePath(path);
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                List<DirEntry> entries = new ArrayList<>();
                for (DirEntry e : sftp.readDir(dir)) {
                    String name = e.getFilename();
                    if (".".equals(name) || "..".equals(name)) continue;
                    entries.add(e);
                }
                entries.sort(Comparator.comparing(DirEntry::getFilename));
                List<FileDtos.FileEntry> result = new ArrayList<>();
                for (DirEntry e : entries) {
                    Attributes a = e.getAttributes();
                    String full = dir.equals("/") ? "/" + e.getFilename() : dir + "/" + e.getFilename();
                    result.add(new FileDtos.FileEntry(
                            e.getFilename(), full, typeOf(a), a.getSize(),
                            permissions(a.getPermissions()), a.getOwner(), a.getGroup(), formatTime(a)));
                }
                return new FileDtos.DirectoryListing(dir, result, result.size());
            } catch (IOException ex) {
                throw new BusinessException(502, "读取目录失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileContent readText(Long hostId, Long credentialId, String path) {
        String file = normalizePath(path);
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                Attributes attrs = sftp.stat(file);
                if (attrs.isDirectory()) {
                    throw new BusinessException(400, "该路径是目录，无法以文本方式读取");
                }
                if (attrs.getSize() > MAX_TEXT_BYTES) {
                    return new FileDtos.FileContent(file, "", attrs.getSize(), true);
                }
                byte[] bytes = readAll(sftp, file);
                return new FileDtos.FileContent(file, new String(bytes, StandardCharsets.UTF_8), bytes.length, false);
            } catch (IOException ex) {
                throw new BusinessException(502, "读取文件失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    /** 下载文件：返回字节数组与建议文件名。 */
    public DownloadResult download(Long hostId, Long credentialId, String path) {
        String file = normalizePath(path);
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                Attributes attrs = sftp.stat(file);
                if (attrs.isDirectory()) throw new BusinessException(400, "不能下载目录");
                byte[] bytes = readAll(sftp, file);
                auditService.record("FILE_DOWNLOAD", "managed_host", "下载文件 " + file + " 于 " + host.getName());
                return new DownloadResult(bytes, basename(file));
            } catch (IOException ex) {
                throw new BusinessException(502, "下载文件失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileOpResult upload(Long hostId, Long credentialId, String dir, String filename, byte[] content) {
        String parent = normalizePath(dir);
        String name = basename(filename);
        if (name.isEmpty() || name.contains("/") || name.contains("\\")) {
            throw new BusinessException(400, "文件名不合法");
        }
        String target = parent.equals("/") ? "/" + name : parent + "/" + name;
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                try (OutputStream out = sftp.write(target,
                        SftpClient.OpenMode.Write, SftpClient.OpenMode.Create, SftpClient.OpenMode.Truncate)) {
                    out.write(content);
                    out.flush();
                }
                auditService.record("FILE_UPLOAD", "managed_host", "上传文件 " + target + " 于 " + host.getName());
                return new FileDtos.FileOpResult(true, "文件已上传：" + name);
            } catch (IOException ex) {
                throw new BusinessException(502, "上传文件失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileOpResult writeText(Long hostId, Long credentialId, String path, String content) {
        String file = normalizePath(path);
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                try (OutputStream out = sftp.write(file,
                        SftpClient.OpenMode.Write, SftpClient.OpenMode.Create, SftpClient.OpenMode.Truncate)) {
                    out.write(content.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                auditService.record("FILE_WRITE", "managed_host", "写入文件 " + file + " 于 " + host.getName());
                return new FileDtos.FileOpResult(true, "文件已保存");
            } catch (IOException ex) {
                throw new BusinessException(502, "保存文件失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileOpResult mkdir(Long hostId, Long credentialId, String parent, String name) {
        String dir = normalizePath(parent);
        String simple = basename(name);
        if (simple.isEmpty() || simple.contains("/") || simple.contains("\\")) {
            throw new BusinessException(400, "目录名不合法");
        }
        String target = dir.equals("/") ? "/" + simple : dir + "/" + simple;
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                sftp.mkdir(target);
                return new FileDtos.FileOpResult(true, "目录已创建：" + simple);
            } catch (IOException ex) {
                throw new BusinessException(502, "创建目录失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileOpResult delete(Long hostId, Long credentialId, String path) {
        String file = normalizePath(path);
        if (file.equals("/")) throw new BusinessException(400, "不能删除根目录");
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                Attributes a = sftp.stat(file);
                if (a.isDirectory()) {
                    sftp.rmdir(file);
                } else {
                    sftp.remove(file);
                }
                auditService.record("FILE_DELETE", "managed_host", "删除 " + file + " 于 " + host.getName());
                return new FileDtos.FileOpResult(true, "已删除：" + basename(file));
            } catch (IOException ex) {
                throw new BusinessException(502, "删除失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public FileDtos.FileOpResult rename(Long hostId, Long credentialId, String from, String to) {
        String src = normalizePath(from);
        String dst = normalizePath(to);
        if (src.equals("/") || dst.equals("/")) throw new BusinessException(400, "路径不合法");
        ManagedHost host = findHost(hostId);
        try (SshHandle handle = connectionService.open(host, credentialService.loadForHost(hostId, credentialId))) {
            SftpClient sftp = openSftp(handle);
            try {
                sftp.rename(src, dst);
                auditService.record("FILE_RENAME", "managed_host", "重命名 " + src + " -> " + dst + " 于 " + host.getName());
                return new FileDtos.FileOpResult(true, "已重命名：" + basename(dst));
            } catch (IOException ex) {
                throw new BusinessException(502, "重命名失败：" + ex.getMessage());
            } finally {
                closeQuietly(sftp);
            }
        }
    }

    public record DownloadResult(byte[] content, String filename) {}

    /** 创建 SFTP 客户端，将受检异常转换为业务异常。 */
    private static SftpClient openSftp(SshHandle handle) {
        try {
            return SftpClientFactory.instance().createSftpClient(handle.session());
        } catch (IOException ex) {
            throw new BusinessException(502, "打开 SFTP 通道失败：" + ex.getMessage());
        }
    }

    private ManagedHost findHost(Long hostId) {
        return hostRepository.findById(hostId).orElseThrow(() -> BusinessException.notFound("主机"));
    }

    /** 规范化并校验路径：必须绝对路径，禁止 .. 穿越。 */
    private static String normalizePath(String path) {
        String p = path == null || path.isBlank() ? "/" : path.trim();
        if (!p.startsWith("/")) throw new BusinessException(400, "路径必须是绝对路径（以 / 开头）");
        for (String seg : p.split("/")) {
            if ("..".equals(seg)) throw new BusinessException(400, "路径不能包含 ..");
        }
        // 折叠多余斜杠
        p = p.replaceAll("/+", "/");
        return p.length() > 1 && p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }

    private static String basename(String path) {
        if (path == null) return "";
        int i = path.lastIndexOf('/');
        return i < 0 ? path : path.substring(i + 1);
    }

    private static byte[] readAll(SftpClient sftp, String path) throws IOException {
        try (InputStream in = sftp.read(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static String typeOf(Attributes a) {
        if (a.isDirectory()) return "DIR";
        if (a.isSymbolicLink()) return "LINK";
        if (a.isRegularFile()) return "FILE";
        return "OTHER";
    }

    private static String permissions(int mode) {
        StringBuilder sb = new StringBuilder();
        int[] bits = {256, 128, 64, 32, 16, 8, 4, 2, 1};
        char[] chars = {'r', 'w', 'x', 'r', 'w', 'x', 'r', 'w', 'x'};
        for (int i = 0; i < bits.length; i++) sb.append((mode & bits[i]) != 0 ? chars[i] : '-');
        return sb.toString();
    }

    private static String formatTime(Attributes a) {
        java.nio.file.attribute.FileTime mtime = a.getModifyTime();
        if (mtime == null) return "-";
        return LocalDateTime.ofInstant(mtime.toInstant(), ZoneId.systemDefault()).format(TS);
    }

    private static void closeQuietly(SftpClient sftp) {
        try { sftp.close(); } catch (Exception ignored) { }
    }
}
