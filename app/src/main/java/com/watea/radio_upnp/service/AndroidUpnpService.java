/*
 * Copyright (c) 2024-2026. Stephane Treuchot
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to
 * do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package com.watea.radio_upnp.service;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.watea.androidssdpclient.SsdpClient;
import com.watea.androidssdpclient.SsdpService;
import com.watea.radio_upnp.R;
import com.watea.radio_upnp.upnp.Device;
import com.watea.radio_upnp.upnp.RequestController;

import java.net.NetworkInterface;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class AndroidUpnpService extends android.app.Service {
  private static final String LOG_TAG = AndroidUpnpService.class.getSimpleName();
  private static final String DEVICE = "urn:schemas-upnp-org:device:MediaRenderer:";
  private static final String DEVICE_VERSION = "1";
  private static final String AV_TRANSPORT_SERVICE_ID = "AVTransport";
  // s, max time to wait for a device HTTP description fetch before giving up
  // => device HTTP description fetch may be slow on some renderers at startup
  private static final long DEVICE_FETCH_TIMEOUT_S = 20L;
  private final NetworkRequest networkRequest = new NetworkRequest.Builder()
    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) // Not a VPN
    .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) // Validated
    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) // Internet
    .build();
  private final Binder binder = new UpnpService();
  private final RequestController requestController = new RequestController();
  private final Devices devices = new Devices();
  // CopyOnWriteArraySet ensures thread-safe iteration and modification:
  // listener notifications are dispatched from background threads while
  // add/remove can happen from binder threads concurrently
  private final Set<Listener> listeners = new CopyOnWriteArraySet<>();
  private final Listener broadcaster = new Listener() {
    @Override
    public void onDeviceAdd(@NonNull Device device) {
      listeners.forEach(listener -> listener.onDeviceAdd(device));
    }

    @Override
    public void onDeviceRemove(@NonNull Device device) {
      listeners.forEach(listener -> listener.onDeviceRemove(device));
    }

    @Override
    public void onFatalError() {
      listeners.forEach(Listener::onFatalError);
    }

    @Override
    public void onSelectedDeviceChange(@Nullable Device previousDevice, @Nullable Device device) {
      listeners.forEach(listener -> listener.onSelectedDeviceChange(previousDevice, device));
    }
  };
  private final ExecutorService deviceExecutor = Executors.newCachedThreadPool(); // Device HTTP fetches; each one bounded by DEVICE_FETCH_TIMEOUT_S
  private final ConnectivityManager.NetworkCallback connectivityManagerNetworkCallback = new NetworkCallback();
  private final SsdpClient.Listener ssdpClientListener = new SsdpClient.Listener() {
    @Override
    public void onServiceDiscovered(@NonNull SsdpService service) {
      Log.d(LOG_TAG, "Found SsdpService: " + service);
      devices.process(service);
    }

    @Override
    public void onServiceAnnouncement(@NonNull SsdpService service) {
      Log.d(LOG_TAG, "Announce SsdpService: " + service);
      devices.process(service);
    }

    @Override
    public void onFatalError() {
      Log.e(LOG_TAG, "onFatalError");
      broadcaster.onFatalError();
    }

    @Override
    public void onStop() {
      Log.d(LOG_TAG, "onStop");
      devices.clear();
    }
  };
  private ConnectivityManager connectivityManager;
  private NetworkProxy networkProxy;
  private SsdpClient ssdpClient;

  @Override
  public void onCreate() {
    super.onCreate();
    // Order matters
    networkProxy = new NetworkProxy(AndroidUpnpService.this);
    ssdpClient = new SsdpClient(this, DEVICE + DEVICE_VERSION, ssdpClientListener);
    connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
    // Main thread, as onDestroy(): no network callback can restart the SSDP client after its stop
    connectivityManager.registerNetworkCallback(networkRequest, connectivityManagerNetworkCallback, new Handler(Looper.getMainLooper()));
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    connectivityManager.unregisterNetworkCallback(connectivityManagerNetworkCallback);
    // Clear listeners BEFORE stopping the SSDP client to prevent
    // spurious onDeviceRemove() notifications during shutdown
    listeners.clear();
    ssdpClient.stop();
    // Shut down the device fetch executor
    deviceExecutor.shutdownNow();
    requestController.shutdown();
  }

  @Override
  @Nullable
  public IBinder onBind(Intent intent) {
    return binder;
  }

  private void updateSsdp() {
    final NetworkInterface lanNetworkInterface = networkProxy.getLanNetworkInterface();
    if (lanNetworkInterface == null) {
      ssdpClient.stop();
    } else {
      ssdpClient.start(lanNetworkInterface);
    }
  }

  public interface Listener {
    default void onDeviceAdd(@NonNull Device device) {
    }

    default void onDeviceRemove(@NonNull Device device) {
    }

    default void onFatalError() {
    }

    default void onSelectedDeviceChange(@Nullable Device previousDevice, @Nullable Device device) {
    }
  }

  public class UpnpService extends android.os.Binder {
    public void addListener(@NonNull Listener listener) {
      devices.addListener(listener);
    }

    public void clearListeners() {
      listeners.clear();
    }

    // Multicast is not received while screen is off: devices may have expired meanwhile
    public void search() {
      deviceExecutor.execute(ssdpClient::search);
    }

    public void setSelectedDeviceIdentity(@Nullable String selectedDeviceIdentity) {
      final Device previousDevice = getSelectedDevice();
      final SharedPreferences sharedPreferences = getSharedPreferences(getString(R.string.app_name), Context.MODE_PRIVATE);
      sharedPreferences.edit().putString(getString(R.string.key_selected_device), selectedDeviceIdentity).apply();
      broadcaster.onSelectedDeviceChange(previousDevice, getSelectedDevice());
    }

    // Returns null if no device is persisted or if the persisted identity is no longer known
    @Nullable
    public Device getSelectedDevice() {
      final String selectedDeviceIdentity = getSharedPreferences(getString(R.string.app_name), Context.MODE_PRIVATE).getString(getString(R.string.key_selected_device), null);
      return (selectedDeviceIdentity == null) ? null : devices.get(selectedDeviceIdentity);
    }

    @NonNull
    RequestController getRequestController() {
      return requestController;
    }

    // Returns null if no device is selected OR if the selected device is no longer alive
    @Nullable
    Device getActiveSelectedDevice() {
      final Device result = getSelectedDevice();
      return ((result == null) || result.isAlive()) ? result : null;
    }
  }

  private class NetworkCallback extends ConnectivityManager.NetworkCallback {
    @Override
    public void onAvailable(@NonNull Network network) {
      updateSsdp();
    }

    @Override
    public void onLost(@NonNull Network network) {
      updateSsdp();
    }
  }

  private class Devices extends HashSet<Device> {
    // Tracks UUIDs currently being fetched to prevent duplicate Device
    // construction when two SSDP announcements for the same UUID arrive in quick succession
    private final Set<String> pendingUUIDs = new HashSet<>();

    // Adds device if it has the expected device type and is not already known
    @Override
    public synchronized boolean add(Device device) {
      final boolean added = !device.isOnError() &&
        device.getDeviceType().startsWith(DEVICE) &&
        (device.getShortService(AV_TRANSPORT_SERVICE_ID) != null) &&
        super.add(device);
      if (added) {
        Log.d(LOG_TAG, "Device added: " + device.getDisplayString() + " => " + device.isAlive());
        if (device.isAlive()) {
          broadcaster.onDeviceAdd(device);
        }
      }
      return added;
    }

    @Override
    public synchronized void clear() {
      forEachAlive(broadcaster::onDeviceRemove);
      super.clear();
    }

    @Nullable
    synchronized Device get(@NonNull String uUID) {
      return stream().filter(device -> device.hasUUID(uUID)).findFirst().orElse(null);
    }

    synchronized void process(@NonNull SsdpService service) {
      final String uUID = Device.getUUID(service);
      // Without UUID the device could never be matched again (no update, no byebye)
      if (uUID == null) {
        Log.d(LOG_TAG, "SSDP service without UUID ignored: " + service);
        return;
      }
      final Device knownDevice = get(uUID);
      final SsdpService.Status status = service.getStatus();
      final boolean isAlive = Device.isAlive(status);
      if (knownDevice == null) {
        // Skip BYEBYE/EXPIRED announcements for unknown devices — location is null
        // and there is nothing useful to fetch
        if (!isAlive) {
          return;
        }
        // Skip if this UUID is already being fetched asynchronously —
        // prevents duplicate Device objects from concurrent SSDP announcements
        if (!pendingUUIDs.add(uUID)) {
          Log.d(LOG_TAG, "Device fetch already in progress for UUID: " + uUID);
          return;
        }
        // Submit the blocking HTTP fetch to the executor and
        // enforce a timeout via a second executor task to avoid hanging threads.
        // RejectedExecutionException can occur if the executor is shut down while
        // an SSDP event is still being delivered (race between onDestroy and SsdpClient thread).
        final Future<Device> future;
        try {
          future = deviceExecutor.submit(() -> new Device(service));
        } catch (RejectedExecutionException ignored) {
          pendingUUIDs.remove(uUID);
          return;
        }
        try {
          deviceExecutor.execute(() -> {
            try {
              final Device device = future.get(DEVICE_FETCH_TIMEOUT_S, TimeUnit.SECONDS);
              final Set<Device> embeddedDevices = device.getEmbeddedDevices();
              Log.d(LOG_TAG, "Device found (embedded: " + embeddedDevices.size() + ", onError: " + device.isOnError() + "): " + device.getDisplayString());
              add(device);
              addAll(embeddedDevices);
            } catch (TimeoutException timeoutException) {
              Log.w(LOG_TAG, "Device fetch timed out: " + service);
              future.cancel(true);
            } catch (ExecutionException executionException) {
              Log.e(LOG_TAG, "process: add device failed", executionException.getCause());
            } catch (InterruptedException interruptedException) {
              Thread.currentThread().interrupt();
            } finally {
              // Always release the pending guard, even on failure, so
              // subsequent announcements for this UUID are not permanently blocked
              synchronized (Devices.this) {
                pendingUUIDs.remove(uUID);
              }
            }
          });
        } catch (RejectedExecutionException ignored) {
          future.cancel(true);
          pendingUUIDs.remove(uUID);
        }
      } else if (knownDevice.isAlive() != isAlive) {
        Log.d(LOG_TAG, "Device announcement: " + knownDevice.getDisplayString() + " => " + status);
        final Consumer<Device> callback = isAlive ? broadcaster::onDeviceAdd : broadcaster::onDeviceRemove;
        Stream.concat(Stream.of(knownDevice), knownDevice.getEmbeddedDevices().stream().filter(this::contains))
          .filter(device -> device.isAlive() != isAlive)
          .forEach(device -> {
            device.setAlive(isAlive);
            callback.accept(device);
          });
      }
    }

    synchronized void addListener(@NonNull Listener listener) {
      forEachAlive(listener::onDeviceAdd);
      listeners.add(listener);
    }

    private void forEachAlive(@NonNull Consumer<Device> action) {
      stream().filter(Device::isAlive).forEach(action);
    }
  }
}