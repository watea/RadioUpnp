/*
 * Copyright (c) 2018-2026. Stephane Treuchot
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

package com.watea.radio_upnp.activity;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;
import com.watea.radio_upnp.R;
import com.watea.radio_upnp.adapter.RadiosMainAdapter;
import com.watea.radio_upnp.adapter.UiUtils;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;
import com.watea.radio_upnp.service.RadioPlayer;
import com.watea.radio_upnp.service.RadioService;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

class PlayerController implements RadiosMainAdapter.CurrentRadioListenerSetter {
  // Button tag = action to perform on next click
  private static final int TAG_ACTION_PLAY = 0;
  private static final int TAG_ACTION_PAUSE = 1;
  private static final String LOG_TAG = PlayerController.class.getSimpleName();
  private static final Handler HANDLER = new Handler(Looper.getMainLooper());
  @NonNull
  private final View playerBarView;
  @NonNull
  private final ImageButton playImageButton;
  @NonNull
  private final ImageButton preferredImageButton;
  @NonNull
  private final ProgressBar progressBar;
  @NonNull
  private final ImageView albumArtImageView;
  @NonNull
  private final LinearLayout playedRadioLinearLayout;
  @NonNull
  private final TextView playedRadioNameTextView;
  @NonNull
  private final TextView playedRadioInformationTextView;
  @NonNull
  private final TextView playedRadioRateTextView;
  @NonNull
  private final UserHint playLongPressUserHint;
  @NonNull
  private final UserHint informationPressUserHint;
  @NonNull
  private final UserHint informationSelectPressUserHint;
  @NonNull
  private final Page playlistPage;
  @NonNull
  private final LinearLayout playlistLinearLayout;
  @NonNull
  private final MainActivity mainActivity;
  @NonNull
  private final SleepController sleepController;
  private final List<Map<String, String>> playInformations = new ArrayList<>();
  private final MediaController.Listener mediaControllerListener = new MediaController.Listener() {
    @Override
    public void onExtrasChanged(@NonNull MediaController controller, @NonNull Bundle extras) {
      String rate = extras.getString(mainActivity.getString(R.string.key_bitrate));
      rate = ((rate == null) || rate.isEmpty()) ? "" : rate + mainActivity.getString(R.string.kbps);
      String mimeType = extras.getString(mainActivity.getString(R.string.key_mime_type));
      mimeType = ((mimeType == null) || mimeType.isEmpty()) ? "" : mimeType;
      final String text = rate + (rate.isEmpty() ? "" : " - ") + mimeType;
      playedRadioRateTextView.setText(text);
    }

    @Override
    public void onDisconnected(@NonNull MediaController controller) {
      Log.d(LOG_TAG, "onDisconnected");
      mediaController = null;
      setDefaultPlayImageButton();
      setPlayImageButtonVisibility(false, false);
    }
  };
  private final Radios.Listener radiosListener = new Radios.Listener() {
    @Override
    public void onChange(@NonNull Radio radio) {
      if (radio == getCurrentRadio()) {
        setPreferredButton(radio.isPreferred());
      }
    }

    @Override
    public void onInitEnd() {
      handleInit();
    }
  };
  private final Player.Listener playerListener = new Player.Listener() {
    @Override
    public void onPlaybackStateChanged(int playbackState) {
      updatePlayButton();
    }

    @Override
    public void onIsPlayingChanged(boolean isPlaying) {
      updatePlayButton();
    }

    @Override
    public void onPlayerErrorChanged(@Nullable PlaybackException error) {
      updatePlayButton();
    }

    @Override
    public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
      onNewCurrentRadio();
    }

    // Manage dynamic data
    @Override
    public void onMediaMetadataChanged(@NonNull MediaMetadata mediaMetadata) {
      final CharSequence displayTitle = mediaMetadata.displayTitle;
      playedRadioInformationTextView.setText((displayTitle == null) ? "" : displayTitle);
      if ((displayTitle != null) && !displayTitle.toString().isEmpty()) {
        // User help for first valid information after a few time
        informationPressUserHint.show();
      }
    }
  };
  @Nullable
  private ListenableFuture<MediaController> controllerFuture;
  // MediaController once connected
  @Nullable
  private MediaController mediaController;
  @Nullable
  private String pendingRadioName;
  private boolean pendingAutoPlay;
  @Nullable
  private Consumer<Radio> listener;
  private int previousPlaybackState = Player.STATE_IDLE;

  @SuppressLint("ClickableViewAccessibility")
  PlayerController(@NonNull MainActivity mainActivity, @NonNull View view, @NonNull SleepController sleepController) {
    this.mainActivity = mainActivity;
    this.sleepController = sleepController;
    playerBarView = view;
    // Build alert dialogs
    playLongPressUserHint = new UserHint(mainActivity, R.string.key_play_long_press_got_it, R.string.play_long_press);
    informationPressUserHint = new UserHint(mainActivity, R.string.key_information_press_got_it, R.string.information_press, 40);
    informationSelectPressUserHint = new UserHint(mainActivity, R.string.key_information_select_press_got_it, R.string.information_select_press, 2);
    // Recently played: tap copies a title, long press copies all
    playlistLinearLayout = new LinearLayout(mainActivity);
    playlistLinearLayout.setOrientation(LinearLayout.VERTICAL);
    playlistPage = new Page(mainActivity, R.string.title_playlist).setView(playlistLinearLayout);
    // Create view
    albumArtImageView = view.findViewById(R.id.album_art_image_view);
    albumArtImageView.setOnClickListener(v -> {
      if (mediaController == null) { // Should not happen
        mainActivity.tell(R.string.radio_connection_waiting);
      } else {
        playInformations.clear();
        final MediaMetadata metadata = mediaController.getMediaMetadata();
        if (metadata.extras != null) {
          final String playInformation = metadata.extras.getString(RadioPlayer.PLAYLIST);
          if (playInformation != null) {
            playInformations.addAll(RadioPlayer.getPlaylist(playInformation));
          }
        }
        if (playInformations.isEmpty()) {
          mainActivity.tell(R.string.radio_no_playlist);
        } else {
          fillPlaylist();
          playlistPage.show();
          informationSelectPressUserHint.show();
        }
      }
    });
    playedRadioLinearLayout = view.findViewById(R.id.played_radio_linear_layout);
    playedRadioNameTextView = view.findViewById(R.id.played_radio_name_text_view);
    playedRadioNameTextView.setSelected(true); // For scrolling
    playedRadioInformationTextView = view.findViewById(R.id.played_radio_information_text_view);
    playedRadioInformationTextView.setSelected(true); // For scrolling
    playedRadioRateTextView = view.findViewById(R.id.played_radio_rate_text_view);
    progressBar = view.findViewById(R.id.progress_bar);
    playImageButton = view.findViewById(R.id.play_image_button);
    final GestureDetector gestureDetector = new GestureDetector(mainActivity, new GestureDetector.SimpleOnGestureListener() {
      @Override
      public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
        onPlayClick();
        return true;
      }

      // Double click
      @Override
      public boolean onDoubleTap(@NonNull MotionEvent e) {
        onPlayDoubleClick();
        return true;
      }

      // No single tap is confirmed after a long press
      @Override
      public void onLongPress(@NonNull MotionEvent e) {
        onPlayLongClick();
      }
    });
    playImageButton.setOnTouchListener((v, event) -> gestureDetector.onTouchEvent(event));
    preferredImageButton = view.findViewById(R.id.preferred_image_button);
    preferredImageButton.setOnClickListener(v -> {
      final Radio radio = getCurrentRadio();
      if (radio == null) {
        mainActivity.tell(R.string.radio_not_defined);
      } else {
        Radios.getInstance().setPreferred(radio, !radio.isPreferred());
      }
    });
  }

  @Override
  public void setListener(@Nullable Consumer<Radio> listener) {
    this.listener = listener;
    // Init listener
    if (this.listener != null) {
      this.listener.accept(getCurrentRadio());
    }
  }

  // Must be called on activity create
  void onActivityCreate() {
    // Create MediaController
    final SessionToken token = new SessionToken(mainActivity, new ComponentName(mainActivity, RadioService.class));
    controllerFuture = new MediaController.Builder(mainActivity, token)
      .setListener(mediaControllerListener)
      .buildAsync();
    controllerFuture.addListener(() -> {
      // Activity may have been destroyed before connection completed
      if (controllerFuture == null) {
        return;
      }
      try {
        // Get a MediaController for the MediaSession
        mediaController = controllerFuture.get();
        mediaController.addListener(playerListener);
        // Connect radios to other components
        Radios.getInstance().addListener(radiosListener);
        // Launch any radio?
        handleInit();
        // Link to the callback controller
        onNewCurrentRadio();
        // Sync existing MediaSession state with UI.
        // Order matters here for display coherence.
        playerListener.onPlaybackStateChanged(mediaController.getPlaybackState());
        final MediaMetadata metadata = mediaController.getMediaMetadata();
        playerListener.onMediaMetadataChanged(metadata);
        mediaControllerListener.onExtrasChanged(mediaController, mediaController.getSessionExtras());
      } catch (ExecutionException | InterruptedException exception) {
        Log.e(LOG_TAG, "onActivityCreate: controller connection failed", exception);
      }
    }, HANDLER::post);
  }

  // Must be called on activity destroy.
  // Handles services.
  void onActivityDestroy() {
    // Disconnect radios to other components
    Radios.getInstance().removeListener(radiosListener);
    // Disconnect controller
    if (mediaController != null) {
      mediaController.removeListener(playerListener);
      mediaController.release();
      mediaController = null;
    }
    if (controllerFuture != null) {
      MediaController.releaseFuture(controllerFuture);
      controllerFuture = null;
    }
  }

  void enableAutoPlay() {
    pendingAutoPlay = true;
  }

  void startReadingFromName(@NonNull String radioName) {
    pendingRadioName = radioName;
    handleInit();
  }

  void startReading(@NonNull Radio radio) {
    if (mediaController == null) {
      mainActivity.tell(R.string.radio_connection_waiting);
    } else if (mainActivity.getUpnpController().checkLocalNetworkAccessFor(radio.getUri())) {
      mediaController.setMediaItem(new MediaItem.Builder().setMediaId(radio.getId()).build());
      mediaController.play();
    }
  }

  void setSleep(boolean isOn) {
    if (mediaController == null) {
      tellNotAvailableController();
    } else {
      sleepController.set(mediaController, isOn, isPlayButtonPause());
    }
  }

  @Nullable
  Radio getCurrentRadio() {
    if (mediaController == null) return null;
    final MediaItem item = mediaController.getCurrentMediaItem();
    if ((item == null) || item.mediaId.isEmpty()) return null;
    return Radios.getInstance().getRadioFromId(item.mediaId);
  }

  private void handleInit() {
    if (!Radios.isInit() || (mediaController == null)) {
      return;
    }
    if (pendingRadioName == null) {
      if (pendingAutoPlay) {
        pendingAutoPlay = false;
        // Start only if no media item is loaded (never started)
        final MediaItem currentItem = mediaController.getCurrentMediaItem();
        if (currentItem == null) {
          final Radio radio = Radios.getInstance().getLastPlayedRadio(mainActivity);
          if (radio != null) {
            startReading(radio);
          }
        }
      }
    } else {
      final Radio radio = Radios.getInstance().getRadioFromName(pendingRadioName);
      if (radio != null) {
        startReading(radio);
      }
      pendingAutoPlay = false;
      pendingRadioName = null;
    }
  }

  private void tellNotAvailableController() {
    mainActivity.tell(R.string.radio_connection_waiting);
  }

  private void onPlayClick() {
    if (mediaController == null) {
      tellNotAvailableController();
      return;
    }
    final Integer tag = (Integer) playImageButton.getTag();
    if (tag == null) {
      Log.e(LOG_TAG, "Internal failure, no action to perform on play button");
      return;
    }
    if (tag == TAG_ACTION_PLAY) {
      final Radio radio = getCurrentRadio();
      if ((radio == null) || mainActivity.getUpnpController().checkLocalNetworkAccessFor(radio.getUri())) {
        mediaController.play();
      }
    } else if (tag == TAG_ACTION_PAUSE) {
      mediaController.pause();
      playLongPressUserHint.show();
    }
  }

  private void onPlayLongClick() {
    if (mediaController == null) {
      tellNotAvailableController();
    } else {
      mediaController.stop();
    }
  }

  private void onPlayDoubleClick() {
    if (mediaController == null) {
      tellNotAvailableController();
    } else {
      sleepController.toggle(mediaController, isPlayButtonPause());
    }
  }

  // Pause button shown = playing
  private boolean isPlayButtonPause() {
    return TAG_ACTION_PAUSE == (Integer) playImageButton.getTag();
  }

  private void updatePlayButton() {
    assert mediaController != null;
    final int playbackState = mediaController.getPlaybackState();
    final boolean isPlaying = mediaController.isPlaying();
    final PlaybackException playerError = mediaController.getPlayerError();
    setDefaultPlayImageButton();
    switch (playbackState) {
      case Player.STATE_READY:
        if (isPlaying) {
          playImageButton.setImageResource(R.drawable.ic_pause_white_24dp);
          playImageButton.setTag(TAG_ACTION_PAUSE);
        }
        setPlayImageButtonVisibility(true, false);
        break;
      case Player.STATE_BUFFERING: {
        final boolean isVisible = onNewCurrentRadio();
        setPlayImageButtonVisibility(isVisible, true);
        break;
      }
      default:
        if (playerError != null) {
          if (getCurrentRadio() == null) {
            setPlayImageButtonVisibility(false, false);
          } else {
            playImageButton.setImageResource(R.drawable.ic_play_arrow_white_24dp);
            playImageButton.setTag(TAG_ACTION_PLAY);
            setPlayImageButtonVisibility(true, false);
          }
          mainActivity.tell((playerError.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED) ?
            R.string.radio_format_error : R.string.radio_connection_error);
        } else {
          if (previousPlaybackState != Player.STATE_IDLE) {
            mainActivity.tell(R.string.media_session_stopped);
          }
          setPlayImageButtonVisibility(onNewCurrentRadio(), false);
        }
    }
    previousPlaybackState = playbackState;
  }

  // true if valid radio, false otherwise
  private boolean onNewCurrentRadio() {
    final Radio radio = getCurrentRadio();
    // Manage radio description
    final boolean isVisible = (radio != null);
    // Bar is hidden until a radio has been selected
    playerBarView.setVisibility(isVisible ? View.VISIBLE : View.GONE);
    albumArtImageView.setVisibility(MainActivityFragment.getVisibleFrom(isVisible));
    playedRadioLinearLayout.setVisibility(MainActivityFragment.getVisibleFrom(isVisible));
    if (isVisible) {
      playedRadioNameTextView.setText(radio.getName());
      albumArtImageView.setImageBitmap(radio.getIcon());
      setPreferredButton(radio.isPreferred());
    } else {
      setDefaultPlayImageButton();
      setPlayImageButtonVisibility(false, false);
    }
    // Tell listener
    if (listener != null) {
      listener.accept(radio);
    }
    return isVisible;
  }

  private void fillPlaylist() {
    playlistLinearLayout.removeAllViews();
    final LayoutInflater layoutInflater = LayoutInflater.from(mainActivity);
    for (final Map<String, String> playInformation : playInformations) {
      final View row = layoutInflater.inflate(R.layout.row_playlist, playlistLinearLayout, false);
      ((TextView) row.findViewById(R.id.row_playlist_date_text_view)).setText(playInformation.get(RadioPlayer.DATE));
      ((TextView) row.findViewById(R.id.row_playlist_information_text_view)).setText(playInformation.get(RadioPlayer.INFORMATION));
      row.setOnClickListener(v -> {
        final String selectedInformation = playInformation.get(RadioPlayer.INFORMATION);
        if (selectedInformation != null) {
          copyToClipBoard(selectedInformation);
        }
        playlistPage.dismiss();
      });
      row.setOnLongClickListener(v -> {
        copyToClipBoard(playInformations.stream()
          .map(item -> item.get(RadioPlayer.INFORMATION))
          .collect(Collectors.joining("\n\n")));
        playlistPage.dismiss();
        return true;
      });
      playlistLinearLayout.addView(row);
    }
  }

  private void copyToClipBoard(@NonNull String string) {
    // Copy to clipboard
    final ClipboardManager clipboard = (ClipboardManager) mainActivity.getSystemService(Context.CLIPBOARD_SERVICE);
    clipboard.setPrimaryClip(ClipData.newPlainText(mainActivity.getString(R.string.radio_information), string));
    // Android 13+ confirms the copy itself
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
      mainActivity.tell(R.string.copied_to_clipboard);
    }
  }

  private void setDefaultPlayImageButton() {
    playImageButton.setImageResource(R.drawable.ic_play_arrow_white_24dp);
    playImageButton.setTag(TAG_ACTION_PLAY);
  }

  private void setPlayImageButtonVisibility(boolean isOn, boolean isWaiting) {
    isWaiting = isOn && isWaiting;
    playImageButton.setEnabled(isOn);
    playImageButton.setVisibility(MainActivityFragment.getVisibleFrom(!isWaiting));
    progressBar.setVisibility(MainActivityFragment.getVisibleFrom(isWaiting));
  }

  private void setPreferredButton(boolean isPreferred) {
    preferredImageButton.setImageResource(UiUtils.getStarResource(isPreferred));
  }
}