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
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.watea.radio_upnp.R;
import com.watea.radio_upnp.adapter.RadiosSearchAdapter;
import com.watea.radio_upnp.model.Radio;
import com.watea.radio_upnp.model.Radios;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.MalformedURLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public abstract class SearchRootFragment extends MainActivityFragment {
  private static final String LOG_TAG = SearchRootFragment.class.getSimpleName();
  private final ExecutorService searchExecutor = Executors.newSingleThreadExecutor();
  private FrameLayout defaultFrameLayout;
  private ProgressBar progressBar;
  private LinearLayout linearLayout;
  private int searchSessionId;
  @Nullable
  private Future<?> currentSearchFuture;
  private AlertDialog searchAlertDialog;
  private RadiosSearchAdapter radiosSearchAdapter;
  private boolean isServerAvailable;

  @Override
  public void onResume() {
    super.onResume();
    // Build search dialog if not yet done
    if (!isServerAvailable) {
      handleSearchAlertDialog();
    }
  }

  @Override
  public void onDestroy() {
    super.onDestroy();
    cancelSearch();
    searchExecutor.shutdown();
  }

  abstract void clearDialog();

  @NonNull
  abstract JSONArray getStations() throws IOException, JSONException;

  abstract void fetchDialogItems() throws IOException, JSONException;

  abstract void setDialogItems();

  // Returns null if station is filtered out
  @Nullable
  abstract Radio toRadio(@NonNull JSONObject station) throws JSONException, MalformedURLException;

  @Override
  int getLayout() {
    return R.layout.content_main;
  }

  @Override
  @NonNull
  View.OnClickListener getFloatingActionButtonOnClickListener() {
    return v -> {
      // If search dialog already built, use it, or else build it
      if (isServerAvailable) {
        searchAlertDialog.show();
      } else {
        handleSearchAlertDialog();
      }
    };
  }

  @Override
  int getTitle() {
    return R.string.title_search;
  }

  @Override
  int getFloatingActionButtonResource() {
    return R.drawable.ic_search_white_24dp;
  }

  @SuppressLint("InflateParams")
  @NonNull
  View onCreateView(@NonNull View view, int viewId) {
    final RecyclerView radiosRecyclerView = view.findViewById(R.id.radios_recycler_view);
    radiosRecyclerView.setLayoutManager(new LinearLayoutManager(view.getContext()));
    defaultFrameLayout = view.findViewById(R.id.default_frame_layout);
    assert getContext() != null;
    final AlertDialog.Builder searchAlertDialogBuilder = new AlertDialog.Builder(getContext());
    final View searchView = LayoutInflater.from(searchAlertDialogBuilder.getContext()).inflate(viewId, null);
    progressBar = searchView.findViewById(R.id.progressBar);
    linearLayout = searchView.findViewById(R.id.linearLayout);
    radiosSearchAdapter = new RadiosSearchAdapter(radiosRecyclerView);
    radiosSearchAdapter.setSelectionListener(() -> {
      if (getActivity() != null) {
        getActivity().invalidateOptionsMenu();
      }
    });
    searchAlertDialog = searchAlertDialogBuilder
      .setView(searchView)
      .setPositiveButton(R.string.action_go, (dialogInterface, i) -> search())
      // Closing the form with nothing to show: leave Search
      .setOnCancelListener(dialogInterface -> {
        if (!radiosSearchAdapter.hasRadios() && isResumed()) {
          onBackPressed();
        }
      })
      .create();
    return searchView;
  }

  boolean isServerAvailable() {
    return isServerAvailable;
  }

  void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
    menuInflater.inflate(R.menu.menu_search, menu);
    // "OK" only makes sense once something is checked
    menu.findItem(R.id.action_all).setVisible(radiosSearchAdapter.hasRadios());
    menu.findItem(R.id.action_done).setVisible(!radiosSearchAdapter.getSelectedRadios().isEmpty());
  }

  boolean onMenuItemSelected(@NonNull MenuItem item) {
    final int id = item.getItemId();
    if (id == R.id.action_all) {
      radiosSearchAdapter.selectAll();
      return true;
    } else if (id == R.id.action_done) {
      Radios.getInstance().addAll(radiosSearchAdapter.getSelectedRadios());
      getMainActivity().showRadios();
      return true;
    }
    return false;
  }

  private void search() {
    final int currentSession = ++searchSessionId;
    radiosSearchAdapter.clear();
    defaultFrameLayout.setVisibility(View.VISIBLE);
    tell(R.string.wait_search);
    cancelSearch();
    currentSearchFuture = searchExecutor.submit(() -> {
      final JSONArray stations;
      try {
        stations = getStations();
      } catch (IOException | JSONException exception) {
        protectedRunOnUiThread(() -> tell(R.string.radio_search_failure));
        return;
      }
      for (int i = 0; i < stations.length(); i++) {
        if (Thread.currentThread().isInterrupted()) {
          return;
        }
        try {
          final Radio radio = toRadio(stations.getJSONObject(i));
          if (radio != null) {
            protectedRunOnUiThread(() -> {
              // Ignore old search results
              if (currentSession != searchSessionId) {
                return;
              }
              radiosSearchAdapter.add(radio);
              if (defaultFrameLayout.getVisibility() == View.VISIBLE) {
                defaultFrameLayout.setVisibility(View.INVISIBLE);
              }
            });
          }
        } catch (JSONException | MalformedURLException exception) {
          Log.w(LOG_TAG, "search: malformed JSON for radio");
        }
      }
      protectedRunOnUiThread(() ->
        tell(((currentSession == searchSessionId) && (radiosSearchAdapter.getItemCount() == 0)) ? R.string.no_radio_found : R.string.search_done));
    });
  }

  private void cancelSearch() {
    if ((currentSearchFuture != null) && !currentSearchFuture.isDone()) {
      currentSearchFuture.cancel(true);
      protectedRunOnUiThread(() -> radiosSearchAdapter.clear());
    }
  }

  private void handleSearchAlertDialog() {
    clearDialog();
    linearLayout.setVisibility(View.GONE);
    progressBar.setVisibility(View.VISIBLE);
    searchAlertDialog.show();
    searchAlertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.GONE);
    currentSearchFuture = searchExecutor.submit(() -> {
      try {
        fetchDialogItems();
        isServerAvailable = true;
      } catch (IOException | JSONException exception) {
        Log.w(LOG_TAG, "handleSearchAlertDialog: radioBrowserServer fetch error", exception);
        isServerAvailable = false;
      }
      protectedRunOnUiThread(() -> {
        if (isServerAvailable) {
          setDialogItems();
          linearLayout.setVisibility(View.VISIBLE);
          progressBar.setVisibility(View.INVISIBLE);
          searchAlertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setVisibility(View.VISIBLE);
        } else {
          tell(R.string.server_not_available);
          searchAlertDialog.hide();
        }
      });
    });
  }
}