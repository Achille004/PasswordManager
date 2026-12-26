package testing.base;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import password.manager.app.base.SingleInstanceLock;

class TestSingleInstanceLock {
    @TempDir
    Path tempDir;

    @Test
    void lockFileIsHiddenAndLockIsReleasedWhenClosed() throws IOException {
        Path lockFile = tempDir.resolve(".instance.lock");
        SingleInstanceLock lock = SingleInstanceLock.tryAcquire(lockFile);

        assertNotNull(lock);
        assertTrue(Files.isHidden(lockFile));
        assertNull(SingleInstanceLock.tryAcquire(lockFile));

        lock.close(); // Release the lock while keeping its file as a stable lock target
        lock.close(); // Try doing it again, should just return silently

        assertTrue(Files.exists(lockFile));
        SingleInstanceLock reacquired = SingleInstanceLock.tryAcquire(lockFile);
        assertNotNull(reacquired);
        reacquired.close();
    }
}
