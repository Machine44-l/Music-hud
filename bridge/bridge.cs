using System;
using System.IO;
using System.Net;
using System.Text;
using System.Threading;
using System.Reflection;
using System.Diagnostics;
using System.Collections;
using System.Collections.Generic;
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

        [ComImport]
        [Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
        class MMDeviceEnumeratorComObject { }

        [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDeviceEnumerator
        {
            int NotImpl1();
            [PreserveSig]
            int GetDefaultAudioEndpoint(int dataFlow, int role, out IMMDevice ppDevice);
        }

        [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDevice
        {
            [PreserveSig]
            int Activate(ref Guid iid, int dwClsCtx, IntPtr pActivationParams, [MarshalAs(UnmanagedType.IUnknown)] out object ppInterface);
        }

        [Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioEndpointVolume
        {
            int NotImpl1();
            int NotImpl2();
            int NotImpl3();
            int NotImpl4();
            [PreserveSig]
            int SetMasterVolumeLevelScalar(float fLevel, ref Guid pguidEventContext);
            int NotImpl5();
            [PreserveSig]
            int GetMasterVolumeLevelScalar(out float pfLevel);
            int NotImpl6();
            int NotImpl7();
            int NotImpl8();
            int NotImpl9();
            [PreserveSig]
            int SetMute([MarshalAs(UnmanagedType.Bool)] bool bMute, ref Guid pguidEventContext);
            [PreserveSig]
            int GetMute([MarshalAs(UnmanagedType.Bool)] out bool pbMute);
        }

        [Guid("C02216F6-8C67-4B5B-9D00-D008E73E0064"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioMeterInformation
        {
            [PreserveSig]
            int GetPeakValue(out float pfPeak);
            [PreserveSig]
            int GetMeteringChannelCount(out int pnChannelCount);
            [PreserveSig]
            int GetChannelsPeakValues(int u32ChannelCount, [Out, MarshalAs(UnmanagedType.LPArray, SizeParamIndex = 0)] float[] afPeakValues);
        }

        [Guid("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioSessionManager2
        {
            int NotImpl1();
            int NotImpl2();
            [PreserveSig]
            int GetSessionEnumerator(out IAudioSessionEnumerator SessionEnum);
        }

        [Guid("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioSessionEnumerator
        {
            [PreserveSig]
            int GetCount(out int SessionCount);
            [PreserveSig]
            int GetSession(int SessionCount, out IAudioSessionControl Session);
        }

        [Guid("F4B1A599-7266-4319-A8CA-E70ACB11E8CD"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioSessionControl { }

        [Guid("bfb7ff88-7239-4fc9-8fa2-07c950be9c6d"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IAudioSessionControl2
        {
            int NotImpl1(); int NotImpl2(); int NotImpl3(); int NotImpl4();
            int NotImpl5(); int NotImpl6(); int NotImpl7(); int NotImpl8(); int NotImpl9();
            [PreserveSig]
            int GetSessionIdentifier([MarshalAs(UnmanagedType.LPWStr)] out string pRetVal);
            [PreserveSig]
            int GetSessionInstanceIdentifier([MarshalAs(UnmanagedType.LPWStr)] out string pRetVal);
            [PreserveSig]
            int GetProcessId(out uint pRetVal);
        }

        static IAudioEndpointVolume cachedEndpointVol = null;
        static DateTime lastAudioDeviceRefresh = DateTime.MinValue;
        static readonly ManualResetEventSlim stateWakeEvent = new ManualResetEventSlim(false);

        static void ReleaseCom(object obj)
        {
            if (obj != null)
            {
                try
                {
                    if (Marshal.IsComObject(obj)) Marshal.ReleaseComObject(obj);
                }
                catch { }
            }
        }

        // Live 30Hz per-session beat & stereo EQ outputs
        static volatile bool liveMusicPlaying = false;
        static volatile string liveSourceAppHint = "";
        static volatile float liveBeat = 0f;
        static volatile float liveEq0 = 0f;
        static volatile float liveEq1 = 0f;
        static volatile float liveEq2 = 0f;
        static volatile bool liveMeterActive = false;

        static void EnsureAudioInterfaces()
        {
            DateTime now = DateTime.UtcNow;
            if (cachedEndpointVol != null && (now - lastAudioDeviceRefresh).TotalMilliseconds < 6000)
            {
                return;
            }
            lastAudioDeviceRefresh = now;
            IMMDeviceEnumerator enumerator = null;
            IMMDevice device = null;
            try
            {
                enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorComObject());
                if (enumerator.GetDefaultAudioEndpoint(0, 1, out device) == 0 && device != null)
                {
                    Guid iidVol = typeof(IAudioEndpointVolume).GUID;
                    object objVol;
                    if (device.Activate(ref iidVol, 23, IntPtr.Zero, out objVol) == 0 && objVol != null)
                    {
                        var oldVol = cachedEndpointVol;
                        cachedEndpointVol = (IAudioEndpointVolume)objVol;
                        if (oldVol != null && !object.ReferenceEquals(oldVol, cachedEndpointVol))
                        {
                            ReleaseCom(oldVol);
                        }
                    }
                }
            }
            catch { }
            finally
            {
                ReleaseCom(device);
                ReleaseCom(enumerator);
            }
        }

        static IAudioEndpointVolume GetAudioEndpointVolume()
        {
            EnsureAudioInterfaces();
            return cachedEndpointVol;
        }

        static bool IsExcludedNonMusicProcess(string lowerName)
        {
            if (string.IsNullOrEmpty(lowerName)) return true;
            return lowerName.Contains("java")
                || lowerName.Contains("discord")
                || lowerName.Contains("obs")
                || lowerName.Contains("audiodg")
                || lowerName.Contains("explorer")
                || lowerName.Contains("nvcontainer")
                || lowerName.Contains("steam")
                || lowerName.Contains("teamspeak")
                || lowerName.Contains("mumble");
        }

        static bool MatchesSourceHint(string procLower, string hintLower)
        {
            if (string.IsNullOrEmpty(procLower) || string.IsNullOrEmpty(hintLower)) return false;
            if (hintLower.Contains(procLower) || procLower.Contains(hintLower)) return true;
            if (hintLower.Contains("spotify") && procLower.Contains("spotify")) return true;
            if ((hintLower.Contains("chrome") || hintLower.Contains("crx")) && procLower.Contains("chrome")) return true;
            if ((hintLower.Contains("msedge") || hintLower.Contains("edge")) && procLower.Contains("msedge")) return true;
            if (hintLower.Contains("firefox") && procLower.Contains("firefox")) return true;
            if (hintLower.Contains("opera") && procLower.Contains("opera")) return true;
            if (hintLower.Contains("brave") && procLower.Contains("brave")) return true;
            return false;
        }

        static void RunBeatSamplerLoop()
        {
            List<IAudioMeterInformation> matchedMeters = new List<IAudioMeterInformation>();
            List<IAudioMeterInformation> fallbackMusicMeters = new List<IAudioMeterInformation>();
            IAudioMeterInformation masterMeter = null;
            DateTime lastSessionScan = DateTime.MinValue;
            string scannedHint = "";

            float rollingMax = 0.25f;
            float rollingAvg = 0.10f;
            float prevP = 0f, prevPL = 0f, prevPR = 0f;
            float envBeat = 0f, env0 = 0f, env1 = 0f, env2 = 0f;
            float[] chBuf = new float[8];

            while (true)
            {
                try
                {
                    if (!liveMusicPlaying)
                    {
                        envBeat *= 0.65f;
                        env0 *= 0.65f;
                        env1 *= 0.65f;
                        env2 *= 0.65f;
                        if (envBeat < 0.005f) envBeat = 0f;
                        if (env0 < 0.005f) env0 = 0f;
                        if (env1 < 0.005f) env1 = 0f;
                        if (env2 < 0.005f) env2 = 0f;
                        liveBeat = envBeat;
                        liveEq0 = env0;
                        liveEq1 = env1;
                        liveEq2 = env2;
                        prevP = 0f; prevPL = 0f; prevPR = 0f;
                        Thread.Sleep(250);
                        continue;
                    }

                    DateTime now = DateTime.UtcNow;
                    string curHint = (liveSourceAppHint ?? "").ToLowerInvariant();
                    double rescanInterval = (matchedMeters.Count > 0) ? 4500.0 : 2000.0;
                    if ((now - lastSessionScan).TotalMilliseconds >= rescanInterval || curHint != scannedHint || (matchedMeters.Count == 0 && fallbackMusicMeters.Count == 0))
                    {
                        lastSessionScan = now;
                        scannedHint = curHint;
                        for (int i = 0; i < matchedMeters.Count; i++) ReleaseCom(matchedMeters[i]);
                        for (int i = 0; i < fallbackMusicMeters.Count; i++) ReleaseCom(fallbackMusicMeters[i]);
                        matchedMeters.Clear();
                        fallbackMusicMeters.Clear();
                        ReleaseCom(masterMeter);
                        masterMeter = null;

                        IMMDeviceEnumerator enumerator = null;
                        IMMDevice dev = null;
                        IAudioSessionManager2 sm = null;
                        IAudioSessionEnumerator senum = null;
                        try
                        {
                            enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorComObject());
                            if (enumerator.GetDefaultAudioEndpoint(0, 1, out dev) == 0 && dev != null)
                            {
                                Guid iidM = typeof(IAudioMeterInformation).GUID;
                                object objM;
                                if (dev.Activate(ref iidM, 23, IntPtr.Zero, out objM) == 0 && objM != null)
                                {
                                    masterMeter = (IAudioMeterInformation)objM;
                                }

                                Guid iidSM = typeof(IAudioSessionManager2).GUID;
                                object objSM;
                                if (dev.Activate(ref iidSM, 23, IntPtr.Zero, out objSM) == 0 && objSM != null)
                                {
                                    sm = (IAudioSessionManager2)objSM;
                                    if (sm.GetSessionEnumerator(out senum) == 0 && senum != null)
                                    {
                                        int count = 0;
                                        senum.GetCount(out count);
                                        for (int i = 0; i < count; i++)
                                        {
                                            IAudioSessionControl sc = null;
                                            if (senum.GetSession(i, out sc) == 0 && sc != null)
                                            {
                                                var meter = sc as IAudioMeterInformation;
                                                var sc2 = sc as IAudioSessionControl2;
                                                bool kept = false;
                                                if (meter != null && sc2 != null)
                                                {
                                                    uint pid = 0;
                                                    sc2.GetProcessId(out pid);
                                                    if (pid != 0)
                                                    {
                                                        string pname = "";
                                                        try
                                                        {
                                                            using (var pr = Process.GetProcessById((int)pid))
                                                            {
                                                                pname = pr.ProcessName.ToLowerInvariant();
                                                            }
                                                        }
                                                        catch { }
                                                        if (MatchesSourceHint(pname, curHint))
                                                        {
                                                            matchedMeters.Add(meter);
                                                            kept = true;
                                                        }
                                                        else if (!IsExcludedNonMusicProcess(pname))
                                                        {
                                                            fallbackMusicMeters.Add(meter);
                                                            kept = true;
                                                        }
                                                    }
                                                }
                                                if (!kept) ReleaseCom(sc);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        catch { }
                        finally
                        {
                            ReleaseCom(senum);
                            ReleaseCom(sm);
                            ReleaseCom(dev);
                            ReleaseCom(enumerator);
                        }
                    }

                    float p = 0f, pL = 0f, pR = 0f;
                    bool gotSessionSignal = false;

                    for (int pass = 0; pass < 2 && !gotSessionSignal; pass++)
                    {
                        var list = (pass == 0) ? matchedMeters : fallbackMusicMeters;
                        for (int i = 0; i < list.Count; i++)
                        {
                            var m = list[i];
                            float mp = 0f;
                            if (m.GetPeakValue(out mp) == 0 && mp > p)
                            {
                                p = mp;
                                int chCount = 0;
                                if (m.GetMeteringChannelCount(out chCount) == 0 && chCount >= 2 && chCount <= 8)
                                {
                                    if (m.GetChannelsPeakValues(chCount, chBuf) == 0)
                                    {
                                        pL = chBuf[0];
                                        pR = chBuf[1];
                                    }
                                    else { pL = mp; pR = mp; }
                                }
                                else { pL = mp; pR = mp; }
                            }
                        }
                        if (p > 0.0008f) gotSessionSignal = true;
                    }

                    if (!gotSessionSignal && matchedMeters.Count == 0 && fallbackMusicMeters.Count == 0 && masterMeter != null)
                    {
                        float mp = 0f;
                        if (masterMeter.GetPeakValue(out mp) == 0 && mp > 0.0005f)
                        {
                            p = mp; pL = mp; pR = mp;
                            gotSessionSignal = true;
                        }
                    }

                    liveMeterActive = gotSessionSignal || matchedMeters.Count > 0 || fallbackMusicMeters.Count > 0;

                    if (p < 0.001f)
                    {
                        envBeat *= 0.72f;
                        env0 *= 0.72f;
                        env1 *= 0.72f;
                        env2 *= 0.72f;
                        prevP = 0f; prevPL = 0f; prevPR = 0f;
                    }
                    else
                    {
                        // Adaptive loudness ceiling & 220ms moving average floor
                        if (p > rollingMax) rollingMax = p;
                        else rollingMax = Math.Max(0.06f, rollingMax * 0.990f);

                        rollingAvg = rollingAvg * 0.88f + p * 0.12f;

                        // Positive onset flux (kick / snare / note transients)
                        float flux = Math.Max(0f, p - prevP);
                        float fluxL = Math.Max(0f, pL - prevPL);
                        float fluxR = Math.Max(0f, pR - prevPR);
                        prevP = p; prevPL = pL; prevPR = pR;

                        float normL = Math.Min(1f, pL / rollingMax);
                        float normR = Math.Min(1f, pR / rollingMax);
                        float normM = Math.Min(1f, ((pL + pR) * 0.5f) / rollingMax);

                        // Energy surge above rolling average isolates drum beats from loud steady pads
                        float surge = Math.Max(0f, (p - rollingAvg * 0.82f) / Math.Max(0.04f, rollingMax - rollingAvg * 0.65f));
                        if (surge > 1f) surge = 1f;
                        float kickFlux = Math.Min(1f, (flux / Math.Max(0.05f, rollingMax)) * 2.5f);

                        float rawBeat = Math.Min(1f, surge * 0.70f + kickFlux * 0.85f + (float)Math.Pow(normM, 2.2) * 0.30f);
                        float raw0 = Math.Min(1f, (float)Math.Pow(normL, 1.55) * 0.68f + Math.Min(1f, (fluxL / rollingMax) * 2.1f) * 0.55f + surge * 0.32f);
                        float raw1 = Math.Min(1f, rawBeat * 0.85f + (float)Math.Pow(normM, 1.75) * 0.38f);
                        float raw2 = Math.Min(1f, (float)Math.Pow(normR, 1.55) * 0.62f + Math.Min(1f, Math.Abs(normL - normR) * 1.8f) * 0.45f + Math.Min(1f, (fluxR / rollingMax) * 2.1f) * 0.52f);

                        // Fast attack (0.85), natural decay tuned for 30Hz (33ms step)
                        envBeat = (rawBeat > envBeat) ? (envBeat + (rawBeat - envBeat) * 0.86f) : (envBeat * 0.68f);
                        env0 = (raw0 > env0) ? (env0 + (raw0 - env0) * 0.84f) : (env0 * 0.70f);
                        env1 = (raw1 > env1) ? (env1 + (raw1 - env1) * 0.88f) : (env1 * 0.66f);
                        env2 = (raw2 > env2) ? (env2 + (raw2 - env2) * 0.84f) : (env2 * 0.70f);
                    }

                    liveBeat = envBeat;
                    liveEq0 = env0;
                    liveEq1 = env1;
                    liveEq2 = env2;
                }
                catch { }

                Thread.Sleep(33);
            }
        }

        static void ReadSystemVolume(out int volumePercent, out bool isMuted)
        {
            volumePercent = -1;
            isMuted = false;
            try
            {
                var ep = GetAudioEndpointVolume();
                if (ep != null)
                {
                    float level;
                    bool mute;
                    if (ep.GetMasterVolumeLevelScalar(out level) == 0)
                    {
                        volumePercent = (int)Math.Round(Math.Max(0f, Math.Min(1f, level)) * 100f);
                    }
                    if (ep.GetMute(out mute) == 0)
                    {
                        isMuted = mute;
                    }
                }
            }
            catch { }
        }

        static void AdjustSystemVolume(string cmd, out int volumePercent, out bool isMuted)
        {
            try
            {
                var ep = GetAudioEndpointVolume();
                if (ep != null)
                {
                    float level = 0.5f;
                    bool mute = false;
                    ep.GetMasterVolumeLevelScalar(out level);
                    ep.GetMute(out mute);
                    Guid ctx = Guid.Empty;

                    if (cmd == "volumeUp")
                    {
                        float next = Math.Min(1.0f, (float)(Math.Round(level * 100.0 + 5.0) / 100.0));
                        ep.SetMasterVolumeLevelScalar(next, ref ctx);
                        if (mute)
                        {
                            ep.SetMute(false, ref ctx);
                            mute = false;
                        }
                        volumePercent = (int)Math.Round(next * 100f);
                        isMuted = mute;
                        return;
                    }
                    else if (cmd == "volumeDown")
                    {
                        float next = Math.Max(0.0f, (float)(Math.Round(level * 100.0 - 5.0) / 100.0));
                        ep.SetMasterVolumeLevelScalar(next, ref ctx);
                        volumePercent = (int)Math.Round(next * 100f);
                        isMuted = mute;
                        return;
                    }
                    else if (cmd == "volumeMute")
                    {
                        bool nextMute = !mute;
                        ep.SetMute(nextMute, ref ctx);
                        volumePercent = (int)Math.Round(level * 100f);
                        isMuted = nextMute;
                        return;
                    }
                }
            }
            catch { }

            if (cmd == "volumeUp") SendKey(VK_VOLUME_UP);
            else if (cmd == "volumeDown") SendKey(VK_VOLUME_DOWN);
            else if (cmd == "volumeMute") SendKey(VK_VOLUME_MUTE);
            ReadSystemVolume(out volumePercent, out isMuted);
        }

        static MethodInfo asTaskGeneric;
        static MethodInfo asStreamForRead;
        static Type sessionMgrType;
        static Type mediaPropsType;
        static string configDir;
        static object mgr;
        static DateTime lastMgrRefresh = DateTime.MinValue;
        static string lastSongKey = "";
        static string lastThumbHash = "";
        static string currentCoverFile = "";
        static int coverVersion = 0;
        static DateTime songStartTime = DateTime.MinValue;
        static bool onlineCoverAttempted = false;

        // Instant in-memory state served by /state in <0.05ms without blocking HttpListener
        static volatile string cachedStateJson = "{\"hasSong\":false,\"isPaused\":true,\"title\":\"\",\"author\":\"\",\"album\":\"\",\"coverUrl\":\"\",\"duration\":0,\"progressSeconds\":0,\"progressPercent\":0,\"volume\":-1,\"isMuted\":false,\"audioPeak\":0}";
        static volatile object activeMediaSession = null;

        static object Await(object winRtTask, Type resultType, int timeoutMs = 1200)
        {
            if (winRtTask == null || asTaskGeneric == null || resultType == null) return null;
            try
            {
                var asTask = asTaskGeneric.MakeGenericMethod(resultType);
                dynamic netTask = asTask.Invoke(null, new object[] { winRtTask });
                if (netTask.Wait(timeoutMs))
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
            if (mgr == null || (now - lastMgrRefresh).TotalMilliseconds > 2500)
            {
                try
                {
                    var reqAsync = sessionMgrType.GetMethod("RequestAsync", Type.EmptyTypes).Invoke(null, null);
                    var newMgr = Await(reqAsync, sessionMgrType, 1500);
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

        static bool IsDedicatedMusicApp(string appLower)
        {
            if (string.IsNullOrEmpty(appLower)) return false;
            return appLower.Contains("spotify")
                || appLower.Contains("music")
                || appLower.Contains("ytm")
                || appLower.Contains("itunes")
                || appLower.Contains("tidal")
                || appLower.Contains("deezer")
                || appLower.Contains("foobar")
                || appLower.Contains("aimp")
                || appLower.Contains("vlc");
        }

        static void PickBestMediaSession(dynamic sessionMgr, out dynamic bestSession, out dynamic bestProps, out int bestStatus, out string bestAppId)
        {
            bestSession = null;
            bestProps = null;
            bestStatus = -1;
            bestAppId = "";
            if (sessionMgr == null) return;

            object currentObj = null;
            string currentAppId = "";
            try
            {
                currentObj = sessionMgr.GetCurrentSession();
                if (currentObj != null)
                {
                    currentAppId = (string)((dynamic)currentObj).SourceAppUserModelId ?? "";
                }
            }
            catch { }

            List<object> candidates = new List<object>();
            if (currentObj != null) candidates.Add(currentObj);

            try
            {
                IEnumerable all = sessionMgr.GetSessions() as IEnumerable;
                if (all != null)
                {
                    foreach (object s in all)
                    {
                        if (s != null && !object.ReferenceEquals(s, currentObj))
                        {
                            candidates.Add(s);
                        }
                    }
                }
            }
            catch { }

            int bestScore = -1;
            for (int i = 0; i < candidates.Count; i++)
            {
                dynamic cand = candidates[i];
                try
                {
                    string appId = "";
                    try { appId = (string)cand.SourceAppUserModelId ?? ""; } catch { }

                    // Deduplicate identical app session already scored from GetCurrentSession
                    if (i > 0 && !string.IsNullOrEmpty(appId) && appId == currentAppId && bestScore >= 500)
                    {
                        continue;
                    }

                    int status = -1;
                    try
                    {
                        dynamic pb = cand.GetPlaybackInfo();
                        if (pb != null) status = (int)pb.PlaybackStatus;
                    }
                    catch { }

                    dynamic props = null;
                    try { props = Await(cand.TryGetMediaPropertiesAsync(), mediaPropsType, 1200); } catch { }
                    if (props == null) continue;

                    string t = "";
                    try { t = (string)props.Title; } catch { }
                    if (string.IsNullOrWhiteSpace(t)) continue;

                    int score = (status == 4) ? 1000 : ((status == 5) ? 500 : 100);
                    if (IsDedicatedMusicApp(appId.ToLowerInvariant())) score += 80;
                    if (i == 0) score += 40;

                    if (score > bestScore)
                    {
                        bestScore = score;
                        bestSession = cand;
                        bestProps = props;
                        bestStatus = status;
                        bestAppId = appId;
                    }
                }
                catch { }
            }
        }

        static void RunMediaStateLoop()
        {
            bool prevHasSong = false;
            bool prevIsPaused = true;
            string prevTitle = "";
            string prevAuthor = "";
            string prevAlbum = "";
            string prevCoverUrl = "";
            long prevDuration = 0;
            double prevProgressSec = 0.0;
            double prevProgressPct = 0.0;
            int emptyGraceCount = 0;

            while (true)
            {
                try
                {
                    dynamic sessionMgr = GetSessionManager();
                    dynamic session;
                    dynamic props;
                    int playbackStatus;
                    string sourceAppId;
                    PickBestMediaSession(sessionMgr, out session, out props, out playbackStatus, out sourceAppId);

                    bool hasSong = false;
                    bool isPaused = true;
                    string title = "";
                    string author = "";
                    string album = "";
                    string coverUrl = "";
                    long duration = 0;
                    double progressSeconds = 0.0;
                    double progressPercent = 0.0;

                    if (session != null && props != null)
                    {
                        activeMediaSession = session;
                        title = (string)props.Title ?? "";
                        author = (string)props.Artist ?? "";
                        album = (string)props.AlbumTitle ?? "";

                        if (!string.IsNullOrEmpty(title))
                        {
                            emptyGraceCount = 0;
                            string songKey = title + "_" + author;
                            DateTime now = DateTime.UtcNow;

                            if (songKey != lastSongKey)
                            {
                                lastSongKey = songKey;
                                songStartTime = now;
                                currentCoverFile = "";
                                lastThumbHash = "";
                                onlineCoverAttempted = false;
                            }

                            double elapsedSong = (now - songStartTime).TotalMilliseconds;
                            if (string.IsNullOrEmpty(currentCoverFile) || elapsedSong < 2500)
                            {
                                byte[] thumbBytes = ReadSmtcThumbnail(props);
                                if ((thumbBytes == null || thumbBytes.Length < 100) && !onlineCoverAttempted)
                                {
                                    onlineCoverAttempted = true;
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

                            isPaused = (playbackStatus != 4);

                            dynamic timeline = null;
                            try { timeline = session.GetTimelineProperties(); } catch { }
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
                            prevHasSong = true;
                            prevIsPaused = isPaused;
                            prevTitle = title;
                            prevAuthor = author;
                            prevAlbum = album;
                            prevCoverUrl = coverUrl;
                            prevDuration = duration;
                            prevProgressSec = progressSeconds;
                            prevProgressPct = progressPercent;
                        }
                    }

                    // Protect against transient WinRT hiccups during Alt-Tab (~3s grace)
                    if (!hasSong && prevHasSong && emptyGraceCount < 12)
                    {
                        emptyGraceCount++;
                        hasSong = true;
                        isPaused = prevIsPaused;
                        title = prevTitle;
                        author = prevAuthor;
                        album = prevAlbum;
                        coverUrl = prevCoverUrl;
                        duration = prevDuration;
                        progressSeconds = prevProgressSec;
                        progressPercent = prevProgressPct;
                    }
                    else if (!hasSong)
                    {
                        prevHasSong = false;
                        activeMediaSession = null;
                    }

                    if (hasSong && !string.IsNullOrEmpty(sourceAppId))
                    {
                        liveSourceAppHint = sourceAppId;
                    }
                    liveMusicPlaying = hasSong && !isPaused;

                    int sysVol;
                    bool sysMuted;
                    ReadSystemVolume(out sysVol, out sysMuted);
                    double audioPeak = (!isPaused && hasSong) ? Math.Round((double)liveBeat, 3) : 0.0;

                    cachedStateJson = string.Format(
                        System.Globalization.CultureInfo.InvariantCulture,
                        "{{\"hasSong\":{0},\"isPaused\":{1},\"title\":\"{2}\",\"author\":\"{3}\",\"album\":\"{4}\",\"coverUrl\":\"{5}\",\"duration\":{6},\"progressSeconds\":{7},\"progressPercent\":{8},\"volume\":{9},\"isMuted\":{10},\"audioPeak\":{11}}}",
                        hasSong ? "true" : "false",
                        isPaused ? "true" : "false",
                        EscapeJson(title),
                        EscapeJson(author),
                        EscapeJson(album),
                        EscapeJson(coverUrl),
                        duration,
                        progressSeconds,
                        progressPercent,
                        sysVol,
                        sysMuted ? "true" : "false",
                        audioPeak
                    );
                }
                catch { }

                stateWakeEvent.Reset();
                stateWakeEvent.Wait(500);
            }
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
                string cleanTitle = System.Text.RegularExpressions.Regex.Replace(title ?? "", @"\(.*?\)|\[.*?\]|\bft\.?\b.*|\bfeat\.?\b.*|\bve\b.*", "", System.Text.RegularExpressions.RegexOptions.IgnoreCase).Trim();
                string cleanArtist = System.Text.RegularExpressions.Regex.Replace(artist ?? "", @"\(.*?\)|\[.*?\]|\bft\.?\b.*|\bfeat\.?\b.*|\bve\b.*|,.*", "", System.Text.RegularExpressions.RegexOptions.IgnoreCase).Trim();
                string queryStr = Uri.EscapeDataString((cleanArtist + " " + cleanTitle).Trim());

                using (var wc = new WebClient())
                {
                    wc.Encoding = Encoding.UTF8;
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
                mediaPropsType = Type.GetType("Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType = WindowsRuntime");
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

            Thread stateThread = new Thread(RunMediaStateLoop);
            stateThread.IsBackground = true;
            stateThread.Start();

            Thread beatThread = new Thread(RunBeatSamplerLoop);
            beatThread.IsBackground = true;
            beatThread.Start();

            while (listener.IsListening)
            {
                try
                {
                    var context = listener.GetContext();
                    var request = context.Request;
                    var response = context.Response;
                    response.Headers.Add("Access-Control-Allow-Origin", "*");

                    string path = request.Url.AbsolutePath;

                    // Ultra-fast zero-WinRT 33Hz beat & stereo EQ endpoint (<0.05ms)
                    if (path == "/beat")
                    {
                        string beatJson = string.Format(
                            System.Globalization.CultureInfo.InvariantCulture,
                            "{{\"active\":{0},\"b\":{1:0.###},\"e0\":{2:0.###},\"e1\":{3:0.###},\"e2\":{4:0.###} }}",
                            liveMeterActive ? "true" : "false",
                            liveBeat,
                            liveEq0,
                            liveEq1,
                            liveEq2
                        );
                        byte[] bBuf = Encoding.UTF8.GetBytes(beatJson);
                        response.ContentType = "application/json";
                        response.ContentLength64 = bBuf.Length;
                        response.OutputStream.Write(bBuf, 0, bBuf.Length);
                        response.Close();
                        continue;
                    }

                    if (path == "/command")
                    {
                        string cmd = request.QueryString["cmd"];
                        if (cmd == "shutdown")
                        {
                            byte[] sbuf = Encoding.UTF8.GetBytes("{\"status\":\"bye\"}");
                            response.ContentType = "application/json";
                            response.OutputStream.Write(sbuf, 0, sbuf.Length);
                            response.Close();
                            try { listener.Stop(); } catch { }
                            return;
                        }

                        dynamic session = activeMediaSession;
                        if (session == null)
                        {
                            dynamic sessionMgr = GetSessionManager();
                            if (sessionMgr != null)
                            {
                                try { session = sessionMgr.GetCurrentSession(); } catch { }
                            }
                        }

                        int cmdVol = -1;
                        bool cmdMuted = false;
                        if (cmd == "volumeUp" || cmd == "volumeDown" || cmd == "volumeMute")
                        {
                            AdjustSystemVolume(cmd, out cmdVol, out cmdMuted);
                        }
                        else if (cmd == "searchPlay")
                        {
                            string query = request.QueryString["query"];
                            string platform = request.QueryString["platform"];
                            if (!string.IsNullOrEmpty(query))
                            {
                                try
                                {
                                    bool useSpotify = false;
                                    if (!string.IsNullOrEmpty(platform) && platform.Equals("spotify", StringComparison.OrdinalIgnoreCase))
                                    {
                                        useSpotify = true;
                                    }
                                    else if (string.IsNullOrEmpty(platform) || platform.Equals("auto", StringComparison.OrdinalIgnoreCase))
                                    {
                                        string activeApp = liveSourceAppHint ?? "";
                                        if (string.IsNullOrEmpty(activeApp) && session != null)
                                        {
                                            try { activeApp = (string)session.SourceAppUserModelId; } catch { }
                                        }
                                        if (!string.IsNullOrEmpty(activeApp) && activeApp.IndexOf("spotify", StringComparison.OrdinalIgnoreCase) >= 0)
                                        {
                                            useSpotify = true;
                                        }
                                        else if (System.Diagnostics.Process.GetProcessesByName("Spotify").Length > 0)
                                        {
                                            useSpotify = true;
                                        }
                                    }

                                    if (useSpotify)
                                    {
                                        try
                                        {
                                            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                                            {
                                                FileName = "spotify:search:" + Uri.EscapeDataString(query),
                                                UseShellExecute = true
                                            });
                                        }
                                        catch
                                        {
                                            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                                            {
                                                FileName = "https://open.spotify.com/search/" + Uri.EscapeDataString(query),
                                                UseShellExecute = true
                                            });
                                        }
                                    }
                                    else
                                    {
                                        string searchUrl = "https://music.youtube.com/search?q=" + Uri.EscapeDataString(query);
                                        System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo
                                        {
                                            FileName = searchUrl,
                                            UseShellExecute = true
                                        });
                                    }
                                }
                                catch { }
                            }
                        }
                        else if (session != null)
                        {
                            try
                            {
                                if (cmd == "playPause") Await(session.TryTogglePlayPauseAsync(), typeof(bool), 800);
                                else if (cmd == "next") Await(session.TrySkipNextAsync(), typeof(bool), 800);
                                else if (cmd == "previous") Await(session.TrySkipPreviousAsync(), typeof(bool), 800);
                                stateWakeEvent.Set();
                            }
                            catch { }
                        }
                        if (cmdVol < 0)
                        {
                            ReadSystemVolume(out cmdVol, out cmdMuted);
                        }
                        string cmdJson = string.Format(
                            System.Globalization.CultureInfo.InvariantCulture,
                            "{{\"status\":\"ok\",\"volume\":{0},\"isMuted\":{1}}}",
                            cmdVol,
                            cmdMuted ? "true" : "false"
                        );
                        byte[] buf = Encoding.UTF8.GetBytes(cmdJson);
                        response.ContentType = "application/json";
                        response.ContentLength64 = buf.Length;
                        response.OutputStream.Write(buf, 0, buf.Length);
                        response.Close();
                        continue;
                    }

                    // Instant non-blocking /state response from RunMediaStateLoop cache
                    byte[] buffer = Encoding.UTF8.GetBytes(cachedStateJson);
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
