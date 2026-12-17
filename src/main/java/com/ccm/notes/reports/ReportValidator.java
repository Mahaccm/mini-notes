package com.ccm.notes.reports;

import java.util.Locale;
import java.util.regex.Pattern;

import com.ccm.notes.InvalidRequestException;

// All upload rules in one place (no Spring, easy to unit test).
final class ReportValidator {

    static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    private static final int MAX_NAME = 100;

    private ReportValidator() {
    }

    static String validId(String value, String label) {
        if (value == null || !ID.matcher(value).matches()) {
            throw new InvalidRequestException(label
                    + " must be 1-40 characters: letters, digits, hyphen or underscore");
        }
        return value;
    }

    /** Checks size, extension and the real file content; returns the content type to store. */
    static String validateFile(String originalName, byte[] content) {
        if (content == null || content.length == 0) {
            throw new InvalidRequestException("Please choose a file");
        }
        if (content.length > MAX_BYTES) {
            throw new InvalidRequestException("The file is larger than 10 MB");
        }
        String ext = extension(originalName);
        String expected = switch (ext) {
            case "pdf" -> "application/pdf";
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            default -> throw new InvalidRequestException("Only PDF, JPG and PNG files are allowed");
        };
        String detected = detect(content);
        if (!expected.equals(detected)) {
            throw new InvalidRequestException("The file content does not match its extension");
        }
        return detected;
    }

    /** Content type by magic bytes, or null if it is none of the three allowed types. */
    static String detect(byte[] c) {
        if (startsWith(c, '%', 'P', 'D', 'F', '-')) {
            return "application/pdf";
        }
        if (startsWith(c, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(c, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        return null;
    }

    private static boolean startsWith(byte[] c, int... sig) {
        if (c.length < sig.length) {
            return false;
        }
        for (int i = 0; i < sig.length; i++) {
            if ((c[i] & 0xFF) != sig[i]) {
                return false;
            }
        }
        return true;
    }

    private static String extension(String name) {
        String base = baseName(name);
        int dot = base.lastIndexOf('.');
        return dot < 0 ? "" : base.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String baseName(String name) {
        if (name == null) {
            return "";
        }
        int cut = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        return name.substring(cut + 1);
    }

    /** Safe file name: no folders, only letters, digits, dot, hyphen, underscore; at most 100 chars. */
    static String sanitizeFileName(String name) {
        String base = baseName(name).replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("^\\.+", "");
        if (base.isEmpty()) {
            base = "file";
        }
        if (base.length() > MAX_NAME) {
            int dot = base.lastIndexOf('.');
            String ext = dot > 0 && base.length() - dot <= 10 ? base.substring(dot) : "";
            base = base.substring(0, MAX_NAME - ext.length()) + ext;
        }
        return base;
    }

    static String objectPath(String clinicId, String patientId, java.util.UUID uuid, String sanitizedName) {
        return "clinic_" + clinicId + "/patient_" + patientId + "/" + uuid + "-" + sanitizedName;
    }
}
