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

package com.watea.radio_upnp.model;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.StarRating;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;

@SuppressLint("StaticInitializerThreadConstraint")
public class Radio {
  public static final String DEFAULT_MIME = "audio/mpeg";
  @NonNull
  public static final Radio DUMMY_RADIO;
  private static final int RADIO_ICON_SIZE = 300;
  private static final String LOG_TAG = Radio.class.getSimpleName();
  private static final String CSV_SPACER = ";";
  private static final String CSV_QUOTE = "\"";
  static final String EXPORT_HEAD =
    export("name") + export("url") + export("webPageUrl") + export("isPreferred");
  // Spacer outside quotes
  private static final String CSV_SPLIT = CSV_SPACER + "(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)";
  private static final String ID = "id";
  private static final String NAME = "name";
  private static final String ICON = "icon";
  private static final String URL = "url";
  private static final String WEB_PAGE_URL = "web_page_url";
  private static final String MIME = "mime";
  private static final String QUALITY = "quality";
  private static final String IS_PREFERRED = "is_preferred";
  private static final int DEFAULT = -1;
  private static int lastId = DEFAULT;

  static {
    Radio radio = null;
    try {
      radio = new Radio(
        "DUMMY",
        BitmapFactory.decodeResource(Resources.getSystem(), android.R.drawable.ic_menu_help),
        new URL("http://dummy"),
        null);
    } catch (MalformedURLException malformedURLException) {
      Log.e(LOG_TAG, "Internal failure; bad static init");
    }
    assert radio != null;
    DUMMY_RADIO = radio;
  }

  @NonNull
  private final String id;
  @NonNull
  private final String mime;
  private final int quality;
  @NonNull
  private String name;
  @NonNull
  private Bitmap icon;
  @NonNull
  private String base64Icon; // cache
  @NonNull
  private URL url;
  @Nullable
  private URL webPageUrl;
  @Nullable
  private volatile ConnectionSet connectionSet;
  private boolean isPreferred;

  public Radio(
    @NonNull String name,
    @NonNull Bitmap icon,
    @NonNull URL url,
    @Nullable URL webPageUrl) {
    this(name, icon, null, url, webPageUrl);
  }

  public Radio(@NonNull JSONObject jSONObject, boolean isInit) throws JSONException, MalformedURLException {
    this(
      isInit ? jSONObject.getString(ID) : getNextId(),
      jSONObject.getString(NAME),
      null,
      jSONObject.getString(ICON),
      new URL(jSONObject.getString(URL)),
      getURLFrom(jSONObject.getString(WEB_PAGE_URL)),
      jSONObject.getString(MIME),
      jSONObject.getInt(QUALITY),
      jSONObject.getBoolean(IS_PREFERRED));
  }

  // icon and base64Icon are mutually exclusive, one at least not null
  private Radio(
    @NonNull String id,
    @NonNull String name,
    @Nullable Bitmap icon,
    @Nullable String base64Icon,
    @NonNull URL url,
    @Nullable URL webPageUrl,
    @NonNull String mime,
    int quality,
    boolean isPreferred) {
    this.id = id;
    this.name = name;
    assert (icon == null) != (base64Icon == null);
    this.icon = normalize((icon == null) ? getBitmapFrom(base64Icon) : icon);
    this.base64Icon = (base64Icon == null) ? iconToBase64String() : base64Icon;
    this.url = url;
    this.webPageUrl = webPageUrl;
    this.mime = mime;
    this.quality = quality;
    this.isPreferred = isPreferred;
    lastId = Math.max(lastId, Integer.parseInt(this.id));
  }

  private Radio(
    @NonNull String name,
    @Nullable Bitmap icon,
    @Nullable String base64Icon,
    @NonNull URL url,
    @Nullable URL webPageUrl) {
    this(getNextId(), name, icon, base64Icon, url, webPageUrl, "", DEFAULT, false);
  }

  private Radio(
    @NonNull String name,
    @NonNull String base64Icon,
    @NonNull URL url,
    @Nullable URL webPageUrl) {
    this(name, null, base64Icon, url, webPageUrl);
  }

  @NonNull
  public static Bitmap normalize(@NonNull Bitmap bitmap) {
    final int height = bitmap.getHeight();
    final int width = bitmap.getWidth();
    final int min = Math.min(height, width);
    return createScaledBitmap(
      (height == width) ? bitmap : Bitmap.createBitmap(bitmap, (width - min) / 2, (height - min) / 2, min, min, null, false),
      RADIO_ICON_SIZE);
  }

  // Store bitmap as filename.png
  @NonNull
  public static File storeToFile(
    @NonNull Context context,
    @NonNull Bitmap bitmap,
    @NonNull String fileName) throws IOException {
    fileName = fileName + ".png";
    try (final FileOutputStream fileOutputStream = context.openFileOutput(fileName, Context.MODE_PRIVATE)) {
      if (!bitmap.compress(Bitmap.CompressFormat.PNG, 0, fileOutputStream)) {
        Log.e(LOG_TAG, "bitmapToFile: internal failure");
        throw new FileNotFoundException();
      }
    }
    return new File(context.getFilesDir().getPath() + "/" + fileName);
  }

  @NonNull
  public static Bitmap createScaledBitmap(@NonNull Bitmap bitmap, int size) {
    return Bitmap.createScaledBitmap(bitmap, size, size, true);
  }

  @Nullable
  static Radio getRadioFromCsv(@NonNull String csvLine) {
    final String[] fields = csvLine.split(CSV_SPLIT);
    if (fields.length == 4) {
      try {
        final String name = unquote(fields[0]);
        final URL url = new URL(unquote(fields[1]));
        final URL webPageUrl = getURLFrom(unquote(fields[2]));
        final boolean isPreferred = Boolean.parseBoolean(fields[3]);
        final Radio radio = new Radio(name, DUMMY_RADIO.base64Icon, url, webPageUrl);
        radio.setIsPreferred(isPreferred);
        return radio;
      } catch (MalformedURLException malformedURLException) {
        Log.e(LOG_TAG, "getRadioFromCsv: URL error", malformedURLException);
      }
    } else {
      Log.e(LOG_TAG, "getRadioFromCsv: bad .csv line");
    }
    return null;
  }

  // Unnamed radio is named after URL host
  @Nullable
  static Radio getRadioFromM3u(@Nullable String name, @NonNull String urlLine) {
    try {
      final URL url = new URL(urlLine);
      return new Radio(((name == null) || name.isEmpty()) ? url.getHost() : name, DUMMY_RADIO.base64Icon, url, null);
    } catch (MalformedURLException malformedURLException) {
      Log.e(LOG_TAG, "getRadioFromM3u: URL error", malformedURLException);
    }
    return null;
  }

  @NonNull
  private static byte[] iconToBytes(@NonNull Bitmap bitmap, @NonNull Bitmap.CompressFormat format, int quality) {
    final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
    bitmap.compress(format, quality, byteArrayOutputStream);
    return byteArrayOutputStream.toByteArray();
  }

  @NonNull
  private static String getNextId() {
    return Integer.toString(++lastId);
  }

  @NonNull
  private static String export(@NonNull String string) {
    final boolean isToQuote = string.contains(CSV_SPACER) || string.contains(CSV_QUOTE);
    return (isToQuote ? CSV_QUOTE + string.replace(CSV_QUOTE, CSV_QUOTE + CSV_QUOTE) + CSV_QUOTE : string) + CSV_SPACER;
  }

  @NonNull
  private static String unquote(@NonNull String string) {
    return ((string.length() > 1) && string.startsWith(CSV_QUOTE) && string.endsWith(CSV_QUOTE)) ?
      string.substring(1, string.length() - 1).replace(CSV_QUOTE + CSV_QUOTE, CSV_QUOTE) : string;
  }

  @Nullable
  private static URL getURLFrom(@NonNull String string) throws MalformedURLException {
    return string.isEmpty() ? null : new URL(string);
  }

  @NonNull
  private static Bitmap getBitmapFrom(@NonNull String base64String) {
    final byte[] byteArray = Base64.decode(base64String, Base64.NO_WRAP);
    return BitmapFactory.decodeByteArray(byteArray, 0, byteArray.length);
  }

  @NonNull
  public String getName() {
    return name;
  }

  public void setName(@NonNull String name) {
    this.name = name;
  }

  @NonNull
  public URL getURL() {
    return url;
  }

  public void setURL(@NonNull URL uRL) {
    url = uRL;
    connectionSet = null;
  }

  @NonNull
  public Uri getUri() {
    return Uri.parse(url.toString());
  }

  @Nullable
  public URL getWebPageURL() {
    return webPageUrl;
  }

  public void setWebPageURL(URL webSiteURL) {
    webPageUrl = webSiteURL;
  }

  @Nullable
  public Uri getWebPageUri() {
    return (webPageUrl == null) ? null : Uri.parse(webPageUrl.toString());
  }

  @NonNull
  public Bitmap getIcon() {
    return icon;
  }

  public void setIcon(@NonNull Bitmap icon) {
    this.icon = normalize(icon);
    base64Icon = iconToBase64String();
  }

  public boolean isPreferred() {
    return isPreferred;
  }

  @NonNull
  public String getId() {
    return id;
  }

  @NonNull
  public MediaMetadata.Builder getMediaMetadataBuilder(@NonNull String postfix, @NonNull String information) {
    information = name.equals(information) ? "" : information;
    final String postfixName = name + postfix;
    return new MediaMetadata.Builder()
      .setArtworkData(iconToBytes(), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
      .setTitle(postfixName)
      .setSubtitle(postfixName)
      .setAlbumTitle(information.isEmpty() ? "" : postfixName)
      .setArtist(information)
      .setDisplayTitle(information)
      .setUserRating(new StarRating(5, isPreferred ? 5 : 0));
  }

  @NonNull
  public Bitmap resizeToWidth(int targetWidth) {
    return createScaledBitmap(icon, targetWidth); // Icon is square, see normalize()
  }

  @Nullable
  public ConnectionSet getConnectionSet(@NonNull String userAgent) {
    if (connectionSet == null) {
      try (final okhttp3.Response response = new RadioURL(url).getActualOkHttpResponse(userAgent)) {
        final URL actualUrl = response.request().url().url();
        String contentType = RadioURL.getStreamContentType(response);
        contentType = (contentType == null) ? DEFAULT_MIME : contentType;
        final String icyBr = response.header("icy-br");
        final String contentBitrate = (icyBr == null) ? response.header("Content-Bitrate") : icyBr;
        int bitrate = -1;
        if (contentBitrate != null) {
          try {
            bitrate = Integer.parseInt(contentBitrate.split(",")[0].trim());
          } catch (NumberFormatException numberFormatException) {
            Log.w(LOG_TAG, "getConnectionSet: invalid bitrate header - " + contentBitrate);
          }
        }
        Log.d(LOG_TAG, "ConnectionSet for radio " + name + ": content => " + contentType + " URL => " + actualUrl);
        connectionSet = new ConnectionSet(actualUrl, contentType, bitrate);
      } catch (IOException ioException) {
        Log.d(LOG_TAG, "getConnectionSet: unable to connect", ioException);
      }
    }
    return connectionSet;
  }

  public byte[] iconToBytes(@NonNull Bitmap.CompressFormat format, int quality) {
    return iconToBytes(icon, format, quality);
  }

  @NonNull
  JSONObject getJSONObject() throws JSONException {
    return new JSONObject()
      .put(ID, id)
      .put(NAME, name)
      .put(ICON, base64Icon)
      .put(URL, url.toString())
      .put(WEB_PAGE_URL, (webPageUrl == null) ? "" : webPageUrl.toString())
      .put(MIME, mime)
      .put(QUALITY, quality)
      .put(IS_PREFERRED, isPreferred);
  }

  void setIsPreferred(boolean isPreferred) {
    this.isPreferred = isPreferred;
  }

  @NonNull
  String export() {
    return export(name) +
      export(url.toString()) +
      export((webPageUrl == null) ? "" : webPageUrl.toString()) +
      export(Boolean.toString(isPreferred));
  }

  @NonNull
  String exportM3u() {
    return "#EXTINF:-1," + name + "\n" + url;
  }

  @NonNull
  private byte[] iconToBytes() {
    return iconToBytes(Bitmap.CompressFormat.PNG, 100);
  }

  @NonNull
  private String iconToBase64String() {
    return Base64.encodeToString(iconToBytes(), Base64.DEFAULT);
  }

  public static class ConnectionSet {
    @NonNull
    private final URL url;
    @NonNull
    private final String content;
    private final int bitrate; // -1 if unknown

    public ConnectionSet(@NonNull URL url, @NonNull String content, int bitrate) {
      this.url = url;
      this.content = content;
      this.bitrate = bitrate;
    }

    public int getBitrate() {
      return bitrate;
    }

    @NonNull
    public String getContent() {
      return content;
    }

    @NonNull
    public URL getUrl() {
      return url;
    }
  }
}