package pro.sketchware.core.debug;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.muntashirakon.adb.AdbAuthenticationFailedException;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import org.junit.Test;

public class RemoteDebugReconnectTest {
    @Test
    public void stopsWhenTheDeviceOrAuthorizationIsRejected() {
        assertTrue(
                RemoteDebugManager.isNonRetryableFailure(
                        new RemoteDebugManager.RejectedDeviceException("Android 11 required")));
        assertTrue(
                RemoteDebugManager.isNonRetryableFailure(
                        new RemoteDebugManager.RejectedDeviceException("设备不匹配")));
        assertTrue(RemoteDebugManager.isNonRetryableFailure(new SecurityException()));
        assertTrue(
                RemoteDebugManager.isNonRetryableFailure(new AdbAuthenticationFailedException()));
    }

    @Test
    public void stopsWhenPairingIsRequiredEvenIfTheErrorIsWrapped() {
        var error = new AdbPairingRequiredException("需要配对");
        assertTrue(RemoteDebugManager.isNonRetryableFailure(error));
        assertTrue(
                RemoteDebugManager.isNonRetryableFailure(new IOException("Stream closed", error)));
    }

    @Test
    public void retriesTransientNetworkErrorsRegardlessOfTheirText() {
        assertFalse(RemoteDebugManager.isNonRetryableFailure(new SocketTimeoutException()));
        assertFalse(RemoteDebugManager.isNonRetryableFailure(new ConnectException()));
        assertFalse(
                RemoteDebugManager.isNonRetryableFailure(
                        new IOException("Connection to paired device closed")));
    }
}
