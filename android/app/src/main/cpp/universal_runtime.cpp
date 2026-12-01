#include <dlfcn.h>
#include <dirent.h>
#include <fcntl.h>
#include <sched.h>
#include <sys/resource.h>
#include <unistd.h>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <vector>
#include <algorithm>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <jni.h>

#include <atomic>
#include <filesystem>
#include <fstream>
#include <string>
#include <unordered_map>

#include <rex/app/title_app.h>
#include <rex/cli.h>
#include <rex/kernel/title_runtime.h>
#include <rex/logging/logger.h>
#include <rex/settings_registry.h>
#include <rex/ui/ui_system.h>

#include "platform/android_drivers.h"
#include "platform/touch_input.h"
#include X360_GAME_INIT_HEADER

#define ULOGI(...) __android_log_print(ANDROID_LOG_INFO, "X360Runtime", __VA_ARGS__)
#define ULOGE(...) __android_log_print(ANDROID_LOG_ERROR, "X360Runtime", __VA_ARGS__)

namespace {

std::atomic<bool> g_running{false};
std::atomic<bool> g_focused{true};
std::mutex g_app_mutex;
rex::app::TitleApp* g_app = nullptr;

namespace {
struct AdpfManager;
struct AdpfSession;

class AdpfBooster;
std::mutex g_adpf_mutex;
AdpfBooster* g_adpf = nullptr;

class AdpfBooster {
 public:
  void Start() {
    stop_.store(false);
    {
      std::lock_guard lk(g_adpf_mutex);
      g_adpf = this;
    }
    worker_ = std::thread([this] { Run(); });
  }
  void Stop() {
    {
      std::lock_guard lk(g_adpf_mutex);
      if (g_adpf == this) g_adpf = nullptr;
    }
    {
      std::lock_guard lk(wake_mutex_);
      stop_.store(true);
    }
    wake_cv_.notify_all();
    if (worker_.joinable()) worker_.join();
  }
  void NotifyFocusChanged() { wake_cv_.notify_all(); }

 private:
  static uint64_t ReadSchedNs(int32_t tid) {
    char path[64], buf[96];
    std::snprintf(path, sizeof(path), "/proc/self/task/%d/schedstat", tid);
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;
    ssize_t n = read(fd, buf, sizeof(buf) - 1);
    close(fd);
    if (n <= 0) return 0;
    buf[n] = '\0';
    return std::strtoull(buf, nullptr, 10);
  }

  static bool ReadThreadComm(int32_t tid, char* out, size_t cap) {
    char path[64];
    std::snprintf(path, sizeof(path), "/proc/self/task/%d/comm", tid);
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    ssize_t n = read(fd, out, cap - 1);
    close(fd);
    if (n <= 0) return false;
    out[n] = '\0';
    return true;
  }

  static const cpu_set_t& FastCoresMask() {
    static cpu_set_t mask = []() {
      cpu_set_t m;
      CPU_ZERO(&m);
      long n = sysconf(_SC_NPROCESSORS_CONF);
      if (n <= 2) {
        for (long i = 0; i < std::max(n, 1L); ++i) CPU_SET(i, &m);
        return m;
      }
      uint64_t max_freq = 0;
      std::vector<uint64_t> freqs(n, 0);
      for (long i = 0; i < n; ++i) {
        char path[96];
        std::snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%ld/cpufreq/cpuinfo_max_freq", i);
        int fd = open(path, O_RDONLY | O_CLOEXEC);
        if (fd >= 0) {
          char buf[32];
          ssize_t r = read(fd, buf, sizeof(buf) - 1);
          close(fd);
          if (r > 0) {
            buf[r] = '\0';
            freqs[i] = std::strtoull(buf, nullptr, 10);
            if (freqs[i] > max_freq) max_freq = freqs[i];
          }
        }
      }
      uint64_t min_freq = max_freq;
      for (uint64_t f : freqs) {
        if (f > 0 && f < min_freq) min_freq = f;
      }
      bool added = false;
      if (max_freq > min_freq) {
        for (long i = 0; i < n; ++i) {
          if (freqs[i] > min_freq) {
            CPU_SET(i, &m);
            added = true;
          }
        }
      }
      if (!added) {
        for (long i = 0; i < n; ++i) CPU_SET(i, &m);
      }
      return m;
    }();
    return mask;
  }

  static const cpu_set_t& AllCoresMask() {
    static cpu_set_t mask = []() {
      cpu_set_t m;
      CPU_ZERO(&m);
      long n = std::max(sysconf(_SC_NPROCESSORS_CONF), 1L);
      for (long i = 0; i < n; ++i) CPU_SET(i, &m);
      return m;
    }();
    return mask;
  }

  static void ApplyThreadPlacementAndPriority(int32_t tid, std::string_view comm) {
    const bool focused = g_focused.load(std::memory_order_acquire);
    if (!focused) {
      if (comm.find("GPU Commands") != std::string_view::npos ||
          comm.find("XThread") != std::string_view::npos ||
          comm.find("Main XThread") != std::string_view::npos ||
          comm.find("Vulkan Pipelines") != std::string_view::npos ||
          comm.find("Audio") != std::string_view::npos ||
          comm.find("XMA") != std::string_view::npos) {
        setpriority(PRIO_PROCESS, tid, 19);
        sched_setaffinity(tid, sizeof(cpu_set_t), &AllCoresMask());
      }
      return;
    }
    if (comm.find("GPU Commands") != std::string_view::npos) {
      setpriority(PRIO_PROCESS, tid, -6);
      sched_setaffinity(tid, sizeof(cpu_set_t), &FastCoresMask());
    } else if (comm.find("XThread") != std::string_view::npos ||
               comm.find("Main XThread") != std::string_view::npos) {
      setpriority(PRIO_PROCESS, tid, -4);
      sched_setaffinity(tid, sizeof(cpu_set_t), &FastCoresMask());
    } else if (comm.find("Vulkan Pipelines") != std::string_view::npos) {
      setpriority(PRIO_PROCESS, tid, 4);
    } else if (comm.find("Audio") != std::string_view::npos ||
               comm.find("XMA") != std::string_view::npos) {
      setpriority(PRIO_PROCESS, tid, 0);
    }
  }

  static std::vector<std::pair<int32_t, uint64_t>> Scan() {
    std::vector<std::pair<int32_t, uint64_t>> res;
    DIR* d = opendir("/proc/self/task");
    if (!d) return res;
    char name[64];
    while (const dirent* e = readdir(d)) {
      int32_t tid = std::atoi(e->d_name);
      if (tid > 0 && ReadThreadComm(tid, name, sizeof(name))) {
        std::string_view comm(name);
        if (comm.find("XThread") != std::string_view::npos ||
            comm.find("GPU Commands") != std::string_view::npos ||
            comm.find("Main XThread") != std::string_view::npos ||
            comm.find("x360-main") != std::string_view::npos) {
          ApplyThreadPlacementAndPriority(tid, comm);
          res.push_back({tid, ReadSchedNs(tid)});
        } else if (comm.find("Vulkan Pipelines") != std::string_view::npos ||
                   comm.find("Audio") != std::string_view::npos ||
                   comm.find("XMA") != std::string_view::npos) {
          ApplyThreadPlacementAndPriority(tid, comm);
        }
      }
    }
    closedir(d);
    return res;
  }

  void Run() {
    void* lib = dlopen("libandroid.so", RTLD_NOW);
    if (!lib) return;
    auto get_mgr = reinterpret_cast<AdpfManager* (*)()>(dlsym(lib, "APerformanceHint_getManager"));
    auto create_ses = reinterpret_cast<AdpfSession* (*)(AdpfManager*, const int32_t*, size_t, int64_t)>(
        dlsym(lib, "APerformanceHint_createSession"));
    auto report_act = reinterpret_cast<int (*)(AdpfSession*, int64_t)>(
        dlsym(lib, "APerformanceHint_reportActualWorkDuration"));
    auto close_ses = reinterpret_cast<void (*)(AdpfSession*)>(
        dlsym(lib, "APerformanceHint_closeSession"));
    if (!get_mgr || !create_ses || !report_act || !close_ses) return;

    AdpfManager* mgr = get_mgr();
    if (!mgr) return;

    constexpr int64_t kTargetNs = 16'666'667;  // 60 FPS target
    AdpfSession* session = nullptr;
    std::vector<int32_t> active_tids;
    int cooldown = 0;
    int64_t last_reported_ns = 15'500'000;
    auto prev = Scan();

    while (!stop_.load()) {
      if (!g_focused.load(std::memory_order_acquire)) {
        if (session) {
          close_ses(session);
          session = nullptr;
          active_tids.clear();
        }
        (void)Scan();
        {
          std::unique_lock lk(wake_mutex_);
          wake_cv_.wait(lk, [&] { return g_focused.load(std::memory_order_acquire) || stop_.load(); });
        }
        if (stop_.load()) break;
        prev = Scan();
        continue;
      }
      const int sleep_steps = session ? 4 : 2;
      const int sleep_ms = session ? 500 : 250;
      const uint64_t window_ns = static_cast<uint64_t>(sleep_steps) * sleep_ms * 1'000'000ULL;
      for (int i = 0; i < sleep_steps && !stop_.load(); ++i) {
        if (!g_focused.load(std::memory_order_acquire)) break;
        if (session) {
          report_act(session, last_reported_ns);
        }
        std::unique_lock lk(wake_mutex_);
        wake_cv_.wait_for(lk, std::chrono::milliseconds(sleep_ms),
                          [&] { return !g_focused.load(std::memory_order_acquire) || stop_.load(); });
      }
      if (stop_.load()) break;
      if (!g_focused.load(std::memory_order_acquire)) continue;
      if (cooldown > 0) --cooldown;

      auto curr = Scan();
      std::vector<std::pair<int32_t, uint64_t>> deltas;
      const uint64_t min_active_ns = session ? 200'000'000ULL : 20'000'000ULL;
      for (const auto& [tid, ns] : curr) {
        uint64_t old_ns = 0;
        for (const auto& [otid, ons] : prev) {
          if (otid == tid) { old_ns = ons; break; }
        }
        if (ns > old_ns + min_active_ns) {
          deltas.push_back({tid, ns - old_ns});
        }
      }
      prev = std::move(curr);
      std::sort(deltas.begin(), deltas.end(), [](auto& a, auto& b) { return a.second > b.second; });
      // Adaptive boost: only request extra CPU clocks when a key thread is genuinely CPU-heavy (>70% busy),
      // otherwise report under budget so thermal headroom stays available for Adreno GPU clocks.
      const uint64_t busiest_ns = deltas.empty() ? 0ULL : deltas[0].second;
      const double busiest_util = window_ns ? (static_cast<double>(busiest_ns) / static_cast<double>(window_ns)) : 0.0;
      if (busiest_util > 0.65) {
        last_reported_ns = 18'000'000;  // Steady boost for heavy CPU scenes
      } else if (busiest_util > 0.35) {
        last_reported_ns = 16'800'000;  // Balanced sustainable 60 FPS clocks
      } else {
        last_reported_ns = 14'500'000;  // Relax CPU voltage during GPU-bound/menu phases
      }
      if (deltas.size() > 4) deltas.resize(4);

      std::vector<int32_t> next_tids;
      bool missing_heavy = false;
      for (const auto& [tid, delta] : deltas) {
        next_tids.push_back(tid);
        if (delta > 300'000'000ULL &&
            std::find(active_tids.begin(), active_tids.end(), tid) == active_tids.end()) {
          missing_heavy = true;
        }
      }
      std::sort(next_tids.begin(), next_tids.end());

      if (!next_tids.empty() && (session == nullptr || (missing_heavy && cooldown == 0))) {
        if (session) { close_ses(session); session = nullptr; }
        session = create_ses(mgr, next_tids.data(), next_tids.size(), kTargetNs);
        active_tids = std::move(next_tids);
        cooldown = 3;  // Wait ~6s before recreating so gameplay thread joins promptly
        if (session) {
          ULOGI("ADPF session boosted %zu busiest game threads", active_tids.size());
        }
      }
    }
    if (session) close_ses(session);
  }

  std::atomic<bool> stop_{false};
  std::mutex wake_mutex_;
  std::condition_variable wake_cv_;
  std::thread worker_;
};
}  // namespace

std::unordered_map<std::string, std::string> LoadProps(const std::filesystem::path& path) {
  std::unordered_map<std::string, std::string> kv;
  std::ifstream in(path);
  std::string line;
  while (std::getline(in, line)) {
    if (line.empty() || line[0] == '#') continue;
    auto eq = line.find('=');
    if (eq == std::string::npos) continue;
    std::string k = line.substr(0, eq);
    std::string v = line.substr(eq + 1);
    while (!v.empty() && (v.back() == '\r' || v.back() == '\n')) v.pop_back();
    kv[k] = v;
  }
  return kv;
}

class UniversalX360App final : public rex::app::TitleApp {
 public:
  explicit UniversalX360App(const std::filesystem::path& data_dir)
      : TitleApp(X360_GAME_SLUG_STR, kPPCImageConfig), data_dir_(data_dir) {}

 protected:
  rex::Result<void> OnConfigure(rex::SettingsRegistry& settings) override {
    const auto set = [&](std::string_view name, const std::string& value) -> rex::Result<void> {
      return settings.SetText(rex::SettingLayer::kTitle, name, value);
    };
    auto props = LoadProps(data_dir_ / "settings.properties");
    REX_TRY_VOID(set("app.root", data_dir_.string()));
    REX_TRY_VOID(set("app.user_root", (data_dir_ / "user").string()));
    REX_TRY_VOID(set("app.cache_root", (data_dir_ / "cache").string()));
    REX_TRY_VOID(set("title.game_root", data_dir_.string()));
    REX_TRY_VOID(set("title.metadata_root", (data_dir_ / "metadata").string()));
    REX_TRY_VOID(set("app.log_root", (data_dir_ / "logs").string()));
    REX_TRY_VOID(set("ui.driver", "android"));
    REX_TRY_VOID(set("apu.driver", "aaudio"));
    REX_TRY_VOID(set("apu.mute_unfocused", "true"));
    REX_TRY_VOID(set("hid.drivers", "touch"));
    REX_TRY_VOID(set("gpu.driver", "vulkan"));
    REX_TRY_VOID(set("apu.max_queued_frames", "16"));
    REX_TRY_VOID(set("runtime.writable_code_segments", "true"));
    REX_TRY_VOID(set("runtime.title_memory_mb", "0"));
    REX_TRY_VOID(set("runtime.protect_zero", "false"));
    // Apply launcher settings.properties + real ReXGlue 60fps / low-overhead settings
    std::string res_scale = props.count("resolution_scale") ? props["resolution_scale"] : "1";
    int scale_i = 1;
    try { scale_i = std::max(1, std::min(8, static_cast<int>(std::stof(res_scale)))); } catch (...) {}
    std::string scale_str = std::to_string(scale_i);

    (void)set("gpu.resolution_scale_x", scale_str);
    (void)set("gpu.resolution_scale_y", scale_str);
    (void)set("gpu.anisotropic_override", props.count("anisotropic_override") ? props["anisotropic_override"] : "0");
    // Keep VSync true by default: vsync=false fires 1000Hz guest VBlank interrupts and starves Recent Apps
    bool use_vsync = !props.count("vsync") || props["vsync"] != "false";
    (void)set("gpu.vsync", use_vsync ? "true" : "false");
    (void)set("gpu.frame_limit", (props.count("fps_cap") && !props["fps_cap"].empty()) ? props["fps_cap"] : "60.0");

    // Real Xenos & Vulkan keys (1x MSAA + pre-game shader compile + pure FP32 shaders)
    bool store_shaders = !props.count("vulkan_shader_disk_cache") || props["vulkan_shader_disk_cache"] != "false";
    (void)set("gpu.xenos.native_2x_msaa", "false");
    (void)set("gpu.xenos.force_1x_msaa", "true");
    (void)set("gpu.xenos.readback_resolve", "none");
    (void)set("gpu.xenos.readback_memexport", "false");
    (void)set("gpu.xenos.occlusion_query_enable", "true");
    (void)set("gpu.xenos.direct_host_resolve", "true");
    (void)set("gpu.xenos.execute_unclipped_draw_vs_on_cpu", "true");
    (void)set("gpu.xenos.execute_unclipped_draw_vs_on_cpu_with_scissor", "false");
    (void)set("gpu.xenos.gamma_render_target_as_unorm16", "false");
    (void)set("gpu.xenos.snorm16_render_target_full_range", "false");
    (void)set("gpu.xenos.clear_memory_page_state", "false");
    (void)set("gpu.xenos.store_shaders", store_shaders ? "true" : "false");
    (void)set("gpu.xenos.async_shader_compilation", "true");
    (void)set("gpu.xenos.texture_cache_memory_limit_render_to_texture", "128");
    (void)set("gpu.xenos.texture_cache_memory_limit_soft", "512");
    (void)set("gpu.xenos.texture_cache_memory_limit_hard", "1024");

    (void)set("gpu.vulkan.render_target_path", "rtv");
    (void)set("gpu.vulkan.dynamic_rendering", "false");
    (void)set("gpu.vulkan.submit_on_primary_buffer_end", "false");
    (void)set("gpu.vulkan.pipeline_creation_threads", "4");
    (void)set("gpu.vulkan.async_skip_incomplete_frames", "false");
    (void)set("gpu.vulkan.allow_present_mode_mailbox", "true");
    (void)set("gpu.vulkan.allow_present_mode_immediate", "false");

    // Lower guest/logging CPU overhead
    (void)set("log.level", "warn");
    return rex::Ok();
  }

  void OnRegisterModules(std::vector<rex::IModule*>& modules) override {
    modules.push_back(renut::android::DriverModule());
  }

  void OnTitleExit(rex::kernel::TitleExitReason) override { RequestShutdown(); }

 private:
  std::filesystem::path data_dir_;
};

}  // namespace

static void ForwardSurfaceToGpu(void* native_window, uint32_t width, uint32_t height,
                                bool wait_for_apply) {
  using Fn = void (*)(void*, uint32_t, uint32_t, bool);
  static Fn fn = reinterpret_cast<Fn>(dlsym(RTLD_DEFAULT, "rex_android_set_surface"));
  if (fn) {
    fn(native_window, width, height, wait_for_apply);
  }
}

static void ForwardPausedToGpu(bool paused) {
  using Fn = void (*)(bool);
  static Fn fn = reinterpret_cast<Fn>(dlsym(RTLD_DEFAULT, "rex_android_set_paused"));
  if (fn) {
    fn(paused);
  }
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeStart(JNIEnv* env, jclass, jstring jdir, jobject jsurface) {
  for (int i = 0; i < 100 && g_running.load(); ++i) {
    std::this_thread::sleep_for(std::chrono::milliseconds(25));
  }
  if (g_running.exchange(true)) return;
  g_focused.store(true, std::memory_order_release);
  const char* cdir = env->GetStringUTFChars(jdir, nullptr);
  std::filesystem::path data_dir(cdir ? cdir : "");
  if (cdir) env->ReleaseStringUTFChars(jdir, cdir);

  ANativeWindow* win = ANativeWindow_fromSurface(env, jsurface);
  renut::android::SetSurface(win);

  ULOGI("Starting universal ReXGlue runtime in %s", data_dir.c_str());
  using ResetProgFn = void (*)();
  using MarkDoneFn = void (*)();
  if (auto reset_fn = reinterpret_cast<ResetProgFn>(
          dlsym(RTLD_DEFAULT, "rex_reset_shader_compile_progress"))) {
    reset_fn();
  }
  auto mark_done = []() {
    if (auto done_fn = reinterpret_cast<MarkDoneFn>(
            dlsym(RTLD_DEFAULT, "rex_mark_shader_compile_done"))) {
      done_fn();
    }
  };
  UniversalX360App app(data_dir);
  {
    std::lock_guard lk(g_app_mutex);
    g_app = &app;
  }
  if (auto r = app.Init(rex::CLIArgList{}); !r) {
    mark_done();
    ULOGE("App Init failed: %s", r.error().message.c_str());
  } else if (auto l = app.LaunchTitle(); !l) {
    mark_done();
    ULOGE("LaunchTitle failed: %s", l.error().message.c_str());
  } else {
    mark_done();
    AdpfBooster adpf;
    adpf.Start();
    app.Run();
    ForwardPausedToGpu(false);
    renut::android::SetAudioStreamPaused(false);
    adpf.Stop();
    app.UnloadTitle();
  }
  app.Shutdown();
  {
    std::lock_guard lk(g_app_mutex);
    g_app = nullptr;
  }
  ForwardPausedToGpu(false);
  ForwardSurfaceToGpu(nullptr, 0, 0, true);
  renut::android::SetAudioStreamPaused(false);
  renut::android::SetSurface(nullptr);
  if (win) ANativeWindow_release(win);
  g_running = false;
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeSurfaceChanged(JNIEnv* env, jclass, jobject jsurface, jint width, jint height) {
  ANativeWindow* win = jsurface ? ANativeWindow_fromSurface(env, jsurface) : nullptr;
  uint32_t eff_w = 0;
  uint32_t eff_h = 0;
  if (win) {
    eff_w = width > 0 ? static_cast<uint32_t>(width)
                      : static_cast<uint32_t>(std::max(0, ANativeWindow_getWidth(win)));
    eff_h = height > 0 ? static_cast<uint32_t>(height)
                       : static_cast<uint32_t>(std::max(0, ANativeWindow_getHeight(win)));
  }
  renut::android::SetSurface(win);
  ForwardSurfaceToGpu(win, eff_w, eff_h, win == nullptr);
  renut::android::NotifyResized();
  if (win) ANativeWindow_release(win);
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeSurfaceDestroyed(JNIEnv*, jclass) {
  ForwardSurfaceToGpu(nullptr, 0, 0, true);
  renut::android::SetSurface(nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeSetFocused(JNIEnv*, jclass, jboolean focused) {
  const bool f = (focused == JNI_TRUE);
  g_focused.store(f, std::memory_order_release);
  ForwardPausedToGpu(!f);
  renut::android::SetAudioStreamPaused(!f);
  renut::android::NotifyFocus(f);
  {
    std::lock_guard lk(g_adpf_mutex);
    if (g_adpf) g_adpf->NotifyFocusChanged();
  }
  std::lock_guard lk(g_app_mutex);
  if (g_app && g_running.load()) {
    g_app->GetUI().PostTask([paused = !f] {
      std::lock_guard inner_lk(g_app_mutex);
      if (g_app && g_app->GetTitleRuntime().IsRunning()) {
        g_app->GetTitleRuntime().SetAudioPaused(paused);
      }
    });
  }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_x360android_port_GameActivity_nativeIsRunning(JNIEnv*, jclass) {
  return g_running.load() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeStop(JNIEnv*, jclass) {
  ForwardPausedToGpu(false);
  renut::android::SetAudioStreamPaused(false);
  renut::android::NotifyClose();
  std::lock_guard lk(g_app_mutex);
  if (g_app) g_app->RequestShutdown();
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeButton(JNIEnv*, jclass, jint mask, jboolean down) {
  renut::SetTouchButton(static_cast<uint16_t>(mask), down == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeStick(JNIEnv*, jclass, jint stick, jfloat x, jfloat y) {
  renut::SetTouchStick(stick, x, y);
}

extern "C" JNIEXPORT void JNICALL
Java_com_x360android_port_GameActivity_nativeTrigger(JNIEnv*, jclass, jint trigger, jfloat value) {
  renut::SetTouchTrigger(trigger, value);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_x360android_port_GameActivity_nativeGetFps(JNIEnv*, jclass) {
  using Fn = uint64_t (*)();
  static Fn fn = reinterpret_cast<Fn>(dlsym(RTLD_DEFAULT, "rex_get_presented_frame_count"));
  static uint64_t last_frames = 0;
  static auto last_time = std::chrono::steady_clock::now();
  static int last_fps = 0;
  if (!fn) return 0;
  auto now = std::chrono::steady_clock::now();
  double dt = std::chrono::duration<double>(now - last_time).count();
  if (dt >= 0.45) {
    uint64_t cur = fn();
    last_fps = static_cast<int>((cur - last_frames) / dt + 0.5);
    last_frames = cur;
    last_time = now;
  }
  return last_fps;
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_x360android_port_GameActivity_nativeGetShaderCompileProgress(JNIEnv* env, jclass) {
  using Fn = void (*)(uint32_t*, uint32_t*, uint32_t*);
  static Fn fn = reinterpret_cast<Fn>(dlsym(RTLD_DEFAULT, "rex_get_shader_compile_progress"));
  jint vals[3] = {0, 0, 0};
  if (fn) {
    uint32_t phase = 0, done = 0, total = 0;
    fn(&phase, &done, &total);
    vals[0] = static_cast<jint>(phase);
    vals[1] = static_cast<jint>(done);
    vals[2] = static_cast<jint>(total);
  }
  jintArray arr = env->NewIntArray(3);
  if (arr) {
    env->SetIntArrayRegion(arr, 0, 3, vals);
  }
  return arr;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_x360android_port_GameActivity_nativeGetPresentedFrames(JNIEnv*, jclass) {
  using Fn = uint64_t (*)();
  static Fn fn = reinterpret_cast<Fn>(dlsym(RTLD_DEFAULT, "rex_get_presented_frame_count"));
  return fn ? static_cast<jlong>(fn()) : 0;
}
