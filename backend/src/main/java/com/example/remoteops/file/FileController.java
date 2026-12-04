package com.example.remoteops.file;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.file.dto.FileDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/files/{hostId}")
@RequiredArgsConstructor
public class FileController {

    private final SftpService sftpService;

    @GetMapping("/list")
    @PreAuthorize("hasAuthority('file:view')")
    public ApiResponse<FileDtos.DirectoryListing> list(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(defaultValue = "/") String path) {
        return ApiResponse.ok(sftpService.list(hostId, credentialId, path));
    }

    @GetMapping("/read")
    @PreAuthorize("hasAuthority('file:view')")
    public ApiResponse<FileDtos.FileContent> read(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String path) {
        return ApiResponse.ok(sftpService.readText(hostId, credentialId, path));
    }

    @GetMapping("/download")
    @PreAuthorize("hasAuthority('file:view')")
    public ResponseEntity<byte[]> download(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String path) {
        SftpService.DownloadResult result = sftpService.download(hostId, credentialId, path);
        String encoded = URLEncoder.encode(result.filename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(result.content());
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('file:edit')")
    public ApiResponse<FileDtos.FileOpResult> upload(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(defaultValue = "/") String path,
            @RequestParam("file") MultipartFile file) {
        try {
            return ApiResponse.ok(sftpService.upload(hostId, credentialId, path,
                    file.getOriginalFilename(), file.getBytes()));
        } catch (Exception ex) {
            throw new com.example.remoteops.common.BusinessException(400, "读取上传文件失败：" + ex.getMessage());
        }
    }

    @PutMapping("/write")
    @PreAuthorize("hasAuthority('file:edit')")
    public ApiResponse<FileDtos.FileOpResult> write(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String path,
            @RequestBody String content) {
        return ApiResponse.ok(sftpService.writeText(hostId, credentialId, path, content));
    }

    @PostMapping("/mkdir")
    @PreAuthorize("hasAuthority('file:edit')")
    public ApiResponse<FileDtos.FileOpResult> mkdir(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(defaultValue = "/") String path,
            @RequestParam String name) {
        return ApiResponse.ok(sftpService.mkdir(hostId, credentialId, path, name));
    }

    @DeleteMapping
    @PreAuthorize("hasAuthority('file:edit')")
    public ApiResponse<FileDtos.FileOpResult> delete(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String path) {
        return ApiResponse.ok(sftpService.delete(hostId, credentialId, path));
    }

    @PostMapping("/rename")
    @PreAuthorize("hasAuthority('file:edit')")
    public ApiResponse<FileDtos.FileOpResult> rename(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String from,
            @RequestParam String to) {
        return ApiResponse.ok(sftpService.rename(hostId, credentialId, from, to));
    }
}
