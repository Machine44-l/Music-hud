using System;
using System.IO;
using System.Net;
using System.Text;
using System.Reflection;
using System.Security.Cryptography;
using System.Runtime.InteropServices;

namespace YtmBridge
{
    class Program
    {
        [DllImport("user32.dll")]
        static extern void keybd_event(byte bVk, byte bScan, uint dwFlags, UIntPtr dwExtraInfo);

        const byte VK_VOLUME_MUTE = 0xAD;
        const byte VK_VOLUME_DOWN = 0xAE;
        const byte VK_VOLUME_UP = 0xAF;
        const uint KEYEVENTF_KEYUP = 0x0002;

        static void SendKey(byte vk)
        {
            keybd_event(vk, 0, 0, UIntPtr.Zero);
            keybd_event(vk, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
        }

        static MethodInfo asTaskGeneric;
        static MethodInfo asStreamForRead;
        static Type sessionMgrType;
        static string configDir;
        static object mgr;
        static DateTime lastMgrRefresh = DateTime.MinValue;
        static string lastSongKey = "";
        static string lastThumbHash = "";
        static string currentCoverFile = "";
        static int coverVersion = 0;
        static DateTime songStartTime = DateTime.MinValue;

        static object Await(object winRtTask, Type resultType)
        {
            if (winRtTask == null) return null;
            try
            {
                var asTask = asTaskGeneric.MakeGenericMethod(resultType);
                dynamic netTask = asTask.Invoke(null, new object[] { winRtTask });
                if (netTask.Wait(400))
                {
                    return netTask.Result;
                }
            }
            catch { }
            return null;
        }

        static object GetSessionManager()
        {
            DateTime now = DateTime.UtcNow;
            if (mgr == null || (now - lastMgrRefresh).TotalMilliseconds > 1500)
            {
                try
                {
                    var reqAsync = sessionMgrType.GetMethod("RequestAsync", Type.EmptyTypes).Invoke(null, null);
                    var newMgr = Await(reqAsync, sessionMgrType);
                    if (newMgr != null)
                    {
                        mgr = newMgr;
                        lastMgrRefresh = now;
                    }
                }
                catch { }
            }
            return mgr;
        }

        static byte[] ReadSmtcThumbnail(dynamic props)
        {
            if (props != null && props.Thumbnail != null && asStreamForRead != null)
            {
                try
                {
                    var rasType = Type.GetType("Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime");
                    var ras = Await(props.Thumbnail.OpenReadAsync(), rasType);
                    if (ras != null)
                    {
                        var netStream = (Stream)asStreamForRead.Invoke(null, new object[] { ras });
                        if (netStream != null)
                        {
                            using (var ms = new MemoryStream())
                            {
                                netStream.CopyTo(ms);
                                byte[] bytes = ms.ToArray();
                                netStream.Dispose();
                                if (bytes != null && bytes.Length > 100)
                                {
                                    return bytes;
                                }
                            }
                        }
                    }
                }
                catch { }
            }
            return null;
        }

        static byte[] FetchOnlineCover(string title, string artist)
        {
            try
            {
                string cleanTitle = System.Text.RegularExpressions.Regex.Replace(title, @"\(.*?\) style='display:none'|\[.*?\]|\bft\.?\b|\bfeat\.?\b.*|\bve\b.*", "").Trim();
                string cleanArtist = System.Text.RegularExpressions.Regex.Replace(artist, @"\(.*?\) style='display:none'|\[.*?\]|\bft\.?\b|\bfeat\.?\b.*|\bve\b.*|,.*", "").Trim();
                string queryStr = Uri.EscapeDataString(cleanArtist + " " + cleanTitle);

                using (var wc = new WebClient())
                {
                    wc.Headers.Add("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");
                    string itunesUrl = "https://itunes.apple.com/search?term=" + queryStr + "&media=music&limit=1";
                    string json = wc.DownloadString(itunesUrl);
                    if (!string.IsNullOrEmpty(json) && json.Contains("artworkUrl100"))
                    {
                        int idx = json.IndexOf("\"artworkUrl100\":\"");
                        if (idx >= 0)
                        {
                            int start = idx + 17;
                            int end = json.IndexOf("\"", start);
                            string artUrl = json.Substring(start, end - start).Replace("100x100bb", "600x600bb");
                            return wc.DownloadData(artUrl);
                        }
                    }
                }
            }
            catch { }
            return null;
        }

        static void Main(string[] args)
        {
            try
            {
                ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072 | (SecurityProtocolType)768 | (SecurityProtocolType)192 | (SecurityProtocolType)48;
            }
            catch { }

            try
            {
                sessionMgrType = Type.GetType("Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime");
                var extType = Type.GetType("System.WindowsRuntimeSystemExtensions, System.Runtime.WindowsRuntime, Version=4.0.0.0, Culture=neutral, PublicKeyToken=b77a5c561934e089");
                if (extType != null)
                {
                    foreach (var m in extType.GetMethods())
                    {
                        if (m.Name == "AsTask" && m.GetParameters().Length == 1 && m.GetParameters()[0].ParameterType.Name.StartsWith("IAsyncOperation"))
                        {
                            asTaskGeneric = m;
                            break;
                        }
                    }
                }

                var streamExtType = Type.GetType("System.IO.WindowsRuntimeStreamExtensions, System.Runtime.WindowsRuntime, Version=4.0.0.0, Culture=neutral, PublicKeyToken=b77a5c561934e089");
                if (streamExtType != null)
                {
                    foreach (var m in streamExtType.GetMethods())
                    {
                        if (m.Name == "AsStreamForRead" && m.GetParameters().Length == 1)
                        {
                            asStreamForRead = m;
                            break;
                        }
                    }
                }
            }
            catch { }

            configDir = AppDomain.CurrentDomain.BaseDirectory;
            if (string.IsNullOrEmpty(configDir) || !Directory.Exists(configDir))
            {
                configDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft\\config");
            }

            try
            {
                foreach (var f in Directory.GetFiles(configDir, "ytmhud_cover_*.png"))
                {
                    try { File.Delete(f); } catch { }
                }
            }
            catch { }

            HttpListener listener = new HttpListener();
            int port = 25588;
            listener.Prefixes.Add("http://127.0.0.1:" + port + "/");

            try
            {
                listener.Start();
            }
            catch
            {
                return;
            }

            while (listener.IsListening)
            {
                try
                {
                    var context = listener.GetContext();
                    var request = context.Request;
                    var response = context.Response;
                    response.Headers.Add("Access-Control-Allow-Origin", "*");

                    string path = request.Url.AbsolutePath;
                    dynamic sessionMgr = GetSessionManager();
                    dynamic session = null;
                    if (sessionMgr != null)
                    {
                        try { session = sessionMgr.GetCurrentSession(); } catch { }
                    }

                    if (path == "/command")
                    {
                        string cmd = request.QueryString["cmd"];
                        if (cmd == "volumeUp")
                        {
                            SendKey(VK_VOLUME_UP);
                        }
                        else if (cmd == "volumeDown")
                        {
                            SendKey(VK_VOLUME_DOWN);
                        }
                        else if (cmd == "volumeMute")
                        {
                            SendKey(VK_VOLUME_MUTE);
                        }
                        else if (cmd == "searchPlay")
                        {
                            string query = request.QueryString["query"];
                            if (!string.IsNullOrEmpty(query))
                            {
                                try
                                {
                                    string searchUrl = "https://music.youtube.com/search?q=" + Uri.EscapeDataString(query);
                                    System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                                    {
                                        FileName = searchUrl,
                                        UseShellExecute = true
                                    });
                                }
                                catch { }
                            }
                        }
                        else if (session != null)
                        {
                            try
                            {
                                if (cmd == "playPause") Await(session.TryTogglePlayPauseAsync(), typeof(bool));
                                else if (cmd == "next") Await(session.TrySkipNextAsync(), typeof(bool));
                                else if (cmd == "previous") Await(session.TrySkipPreviousAsync(), typeof(bool));
                            }
                            catch { }
                        }
                        byte[] buf = Encoding.UTF8.GetBytes("{\"status\":\"ok\"}");
                        response.ContentType = "application/json";
                        response.OutputStream.Write(buf, 0, buf.Length);
                        response.Close();
                        continue;
                    }

                    bool hasSong = false;
                    bool isPaused = true;
                    string title = "";
                    string author = "";
                    string album = "";
                    string coverUrl = "";
                    long duration = 0;
                    double progressSeconds = 0.0;
                    double progressPercent = 0.0;

                    if (session != null)
                    {
                        dynamic props = null;
                        dynamic playbackInfo = null;
                        dynamic timeline = null;

                        try { props = Await(session.TryGetMediaPropertiesAsync(), Type.GetType("Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType = WindowsRuntime")); } catch { }
                        try { playbackInfo = session.GetPlaybackInfo(); } catch { }
                        try { timeline = session.GetTimelineProperties(); } catch { }

                        if (props != null && !string.IsNullOrEmpty((string)props.Title))
                        {
                            title = (string)props.Title;
                            author = (string)props.Artist;
                            album = (string)props.AlbumTitle;

                            string songKey = title + "_" + author;
                            DateTime now = DateTime.UtcNow;

                            if (songKey != lastSongKey)
                            {
                                lastSongKey = songKey;
                                songStartTime = now;
                                currentCoverFile = "";
                                lastThumbHash = "";
                            }

                            double elapsedSong = (now - songStartTime).TotalMilliseconds;
                            if (string.IsNullOrEmpty(currentCoverFile) || elapsedSong < 2500)
                            {
                                byte[] thumbBytes = ReadSmtcThumbnail(props);
                                if (thumbBytes == null || thumbBytes.Length < 100)
                                {
                                    thumbBytes = FetchOnlineCover(title, author);
                                }

                                if (thumbBytes != null && thumbBytes.Length > 0)
                                {
                                    string thumbHash = "";
                                    using (var md5 = MD5.Create())
                                    {
                                        thumbHash = BitConverter.ToString(md5.ComputeHash(thumbBytes));
                                    }

                                    if (thumbHash != lastThumbHash)
                                    {
                                        lastThumbHash = thumbHash;
                                        coverVersion++;

                                        string newFile = Path.Combine(configDir, "ytmhud_cover_" + coverVersion + ".png");
                                        File.WriteAllBytes(newFile, thumbBytes);
                                        currentCoverFile = newFile;

                                        int prevVer = coverVersion - 1;
                                        if (prevVer > 0)
                                        {
                                            string oldFile = Path.Combine(configDir, "ytmhud_cover_" + prevVer + ".png");
                                            try { File.Delete(oldFile); } catch { }
                                        }
                                    }
                                }
                            }

                            isPaused = true;
                            if (playbackInfo != null)
                            {
                                try
                                {
                                    int status = (int)playbackInfo.PlaybackStatus;
                                    if (status == 4) // Playing
                                    {
                                        isPaused = false;
                                    }
                                }
                                catch { }
                            }

                            if (timeline != null)
                            {
                                try
                                {
                                    TimeSpan endT = timeline.EndTime;
                                    if (endT.TotalSeconds > 0)
                                    {
                                        duration = (long)endT.TotalSeconds;
                                        double basePos = ((TimeSpan)timeline.Position).TotalSeconds;

                                        if (!isPaused && timeline.LastUpdatedTime != null)
                                        {
                                            DateTimeOffset lastUpd = timeline.LastUpdatedTime;
                                            double elapsedSince = (DateTimeOffset.UtcNow - lastUpd.ToUniversalTime()).TotalSeconds;
                                            if (elapsedSince > 0 && elapsedSince < 3600)
                                            {
                                                basePos += elapsedSince;
                                            }
                                        }

                                        progressSeconds = Math.Round(Math.Min(basePos, duration), 2);
                                        if (duration > 0)
                                        {
                                            progressPercent = progressSeconds / (double)duration;
                                        }
                                    }
                                    else
                                    {
                                        double elapsedSec = (DateTime.UtcNow - songStartTime).TotalSeconds;
                                        duration = 210;
                                        progressSeconds = Math.Round(Math.Min(elapsedSec, duration), 2);
                                        progressPercent = progressSeconds / (double)duration;
                                    }
                                }
                                catch { }
                            }
                            else
                            {
                                double elapsedSec = (DateTime.UtcNow - songStartTime).TotalSeconds;
                                duration = 210;
                                progressSeconds = Math.Round(Math.Min(elapsedSec, duration), 2);
                                progressPercent = progressSeconds / (double)duration;
                            }

                            if (!string.IsNullOrEmpty(currentCoverFile) && File.Exists(currentCoverFile))
                            {
                                coverUrl = "file://" + currentCoverFile.Replace("\\", "/");
                            }

                            hasSong = true;
                        }
                    }

                    string jsonResponse = string.Format(
                        System.Globalization.CultureInfo.InvariantCulture,
                        "{{\"hasSong\":{0},\"isPaused\":{1},\"title\":\"{2}\",\"author\":\"{3}\",\"album\":\"{4}\",\"coverUrl\":\"{5}\",\"duration\":{6},\"progressSeconds\":{7},\"progressPercent\":{8}}}",
                        hasSong ? "true" : "false",
                        isPaused ? "true" : "false",
                        EscapeJson(title),
                        EscapeJson(author),
                        EscapeJson(album),
                        EscapeJson(coverUrl),
                        duration,
                        progressSeconds,
                        progressPercent
                    );

                    byte[] buffer = Encoding.UTF8.GetBytes(jsonResponse);
                    response.ContentType = "application/json";
                    response.ContentLength64 = buffer.Length;
                    response.OutputStream.Write(buffer, 0, buffer.Length);
                    response.Close();
                }
                catch { }
            }
        }

        static string EscapeJson(string s)
        {
            if (string.IsNullOrEmpty(s)) return "";
            return s.Replace("\\", "\\\\").Replace("\"", "\\\"").Replace("\r", "").Replace("\n", " ");
        }
    }
}
