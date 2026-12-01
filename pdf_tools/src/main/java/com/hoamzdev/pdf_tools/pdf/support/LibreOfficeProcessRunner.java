package com.hoamzdev.pdf_tools.pdf.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.config.properties.LibreOfficeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class LibreOfficeProcessRunner {
    private static final Logger log = LoggerFactory.getLogger(LibreOfficeProcessRunner.class);
    private static final int MAX_CAPTURED_OUTPUT_BYTES = 32 * 1024;

    private final LibreOfficeProperties properties;
    private final Semaphore libreOfficeSemaphore;
    private final LibreOfficeProfileFactory profileFactory;

    public LibreOfficeProcessRunner(
            LibreOfficeProperties properties,
            Semaphore libreOfficeSemaphore,
            LibreOfficeProfileFactory profileFactory) {
        this.properties = properties;
        this.libreOfficeSemaphore = libreOfficeSemaphore;
        this.profileFactory = profileFactory;
    }

    public void runConversion(Path workspaceDir, Path inputFile, Path outputDir, String convertToFilter) {
        boolean acquired = false;
        Process process = null;
        try {
            acquired = libreOfficeSemaphore.tryAcquire(
                    properties.acquireTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                throw new PdfException(HttpStatus.SERVICE_UNAVAILABLE, "libreoffice_busy",
                        "Document conversion queue is busy. Please try again shortly.");
            }

            var profile = profileFactory.createIsolatedProfileUri(workspaceDir);
            List<String> command = buildArguments(profile.uri(), convertToFilter, outputDir, inputFile);

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workspaceDir.toFile());
            pb.redirectErrorStream(true);
            pb.environment().put("HOME", profile.directory().toAbsolutePath().toString());

            process = startProcess(pb);
            final Process started = process;
            CompletableFuture<String> outputFuture = CompletableFuture.supplyAsync(
                    () -> collectProcessOutput(started.getInputStream()));

            int exitCode = waitForResult(process, outputFuture);
            String output = readFutureQuietly(outputFuture);
            if (exitCode != 0) {
                log.warn("LibreOffice exited with code {}: {}", exitCode, output);
                throw PdfException.unprocessable("libreoffice_conversion_failed",
                        "Office document conversion failed with exit code " + exitCode + ".");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                terminateProcessTree(process);
            }
            throw PdfException.internal("libreoffice_interrupted", "Document conversion was interrupted.", ex);
        } finally {
            if (process != null && process.isAlive()) {
                terminateProcessTree(process);
            }
            if (acquired) {
                libreOfficeSemaphore.release();
            }
        }
    }

    public List<String> buildArguments(
            String profileUri, String convertToFilter, Path outputDir, Path inputFile) {
        List<String> args = new ArrayList<>();
        args.add(properties.executable());
        args.add("-env:UserInstallation=" + profileUri);
        args.add("--headless");
        args.add("--nologo");
        args.add("--nodefault");
        args.add("--nofirststartwizard");
        args.add("--norestore");
        args.add("--nolockcheck");
        args.add("--convert-to");
        args.add(convertToFilter);
        args.add("--outdir");
        args.add(outputDir.toAbsolutePath().toString());
        args.add(inputFile.toAbsolutePath().toString());
        return args;
    }

    private Process startProcess(ProcessBuilder pb) {
        try {
            return pb.start();
        } catch (IOException ex) {
            throw PdfException.internal("libreoffice_unavailable",
                    "Could not start LibreOffice executable '" + properties.executable() + "'.", ex);
        }
    }

    private int waitForResult(Process process, CompletableFuture<String> outputFuture) throws InterruptedException {
        boolean finished = process.waitFor(properties.processTimeout().toMillis(), TimeUnit.MILLISECONDS);
        if (!finished) {
            terminateProcessTree(process);
            throw new PdfException(HttpStatus.GATEWAY_TIMEOUT, "libreoffice_timeout",
                    "Document conversion timed out after " + properties.processTimeout().toSeconds() + " seconds.");
        }
        return process.exitValue();
    }

    public void terminateProcessTree(Process process) {
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (Exception ex) {
            log.debug("Failed while destroying descendant processes: {}", ex.getMessage());
        }
        process.destroyForcibly();
        try {
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    public String collectProcessOutput(InputStream stream) {
        byte[] buffer = new byte[4096];
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        try (stream) {
            int read;
            while ((read = stream.read(buffer)) != -1) {
                int remaining = MAX_CAPTURED_OUTPUT_BYTES - captured.size();
                if (remaining > 0) {
                    captured.write(buffer, 0, Math.min(read, remaining));
                }
            }
        } catch (IOException ignored) {
            // Stream closed on process termination.
        }
        return captured.toString(StandardCharsets.UTF_8).trim();
    }

    private static String readFutureQuietly(CompletableFuture<String> future) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return "";
        } catch (ExecutionException | TimeoutException ex) {
            return "";
        }
    }
}
