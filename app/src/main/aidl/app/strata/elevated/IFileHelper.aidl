package app.strata.elevated;

import android.os.ParcelFileDescriptor;

/**
 * File access served by a small helper process that runs as root or as the shell user.
 * Failures are thrown as IllegalStateException with a readable message.
 */
interface IFileHelper {
    /** The uid the helper runs as: 0 for root, 2000 for shell. */
    int uid() = 1;

    /**
     * Streams a folder listing, one item per line:
     * type TAB size TAB modifiedMillis TAB octalMode TAB escapedName
     * where type is d, f, ld (link to folder) or lf (link to file or broken link).
     */
    ParcelFileDescriptor list(String path) = 2;

    /** One listing line for the item at path, or "" if nothing is there. */
    String stat(String path) = 3;

    void createDirectory(String path) = 4;

    void createFile(String path) = 5;

    /** Renames or moves on the same volume. Returns false if a copy is needed instead. */
    boolean rename(String from, String to) = 6;

    /** Deletes a file, or a folder with everything inside it. */
    void delete(String path) = 7;

    /** Starts streaming the file's bytes. Call finish(id) after reading to learn of errors. */
    ParcelFileDescriptor openRead(String path, long id) = 8;

    /** Starts receiving the file's bytes. Call finish(id) after closing to wait for the write. */
    ParcelFileDescriptor openWrite(String path, long id) = 9;

    /** Waits for stream id to complete. Returns "" on success or an error message. */
    String finish(long id) = 10;

    void setLastModified(String path, long millis) = 11;

    void chmod(String path, int mode) = 12;

    void chown(String path, int uid, int gid) = 13;

    /** Hands the helper a token that dies with the app, so the helper knows when the app is gone. */
    void attachClient(IBinder client) = 14;

    /**
     * Runs a shell command (sh -c) in workDir and streams what it prints, errors included.
     * Call waitFor(id) for its exit code and stop(id) to end it early.
     */
    ParcelFileDescriptor run(String command, String workDir, long id) = 17;

    /** Waits for command id to end and returns its exit code (-1 if it was stopped or unknown). */
    int waitFor(long id) = 18;

    /** Ends command id and anything it started. */
    void stop(long id) = 19;

    /** Makes a symbolic link at link that points to target. */
    void symlink(String target, String link) = 20;

    /** The SELinux label of path, such as u:object_r:media_rw_data_file:s0, or "" if it has none. */
    String context(String path) = 21;

    /** Required by Shizuku user services: asks the helper process to exit. */
    void destroy() = 16777114;
}
