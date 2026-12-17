use std::ffi::{CStr, CString, c_char, c_void};
use std::io::Read;
use std::ptr;
use std::sync::{Mutex, OnceLock};

use flate2::read::GzDecoder;
use jni::JNIEnv;
use jni::objects::{JByteArray, JFloatArray, JObject, JString};
use jni::sys::jstring;

#[allow(non_camel_case_types)]
type tinyasr_models = c_void;
#[allow(non_camel_case_types)]
type tinyasr_session = c_void;
#[allow(non_camel_case_types)]
type tinyasr_file = c_void;

unsafe extern "C" {
    fn tinyasr_load(
        asr: *const u8,
        asr_len: usize,
        vad: *const u8,
        vad_len: usize,
        err: *mut c_char,
        err_len: usize,
    ) -> *mut tinyasr_models;
    fn tinyasr_set_para(
        model: *mut tinyasr_models,
        para: *const u8,
        para_len: usize,
        err: *mut c_char,
        err_len: usize,
    ) -> i32;
    fn tinyasr_free(model: *mut tinyasr_models);
    fn tinyasr_set_threads(model: *mut tinyasr_models, threads: u32);
    fn tinyasr_lang_count(model: *const tinyasr_models) -> u32;
    fn tinyasr_lang(model: *const tinyasr_models, index: u32) -> *const c_char;
    fn tinyasr_session_new(
        model: *const tinyasr_models,
        langs: *const c_char,
        start_lang: *const c_char,
        clock: Option<extern "C" fn() -> f64>,
        beam: u32,
        low_cpu: i32,
    ) -> *mut tinyasr_session;
    fn tinyasr_session_push(session: *mut tinyasr_session, pcm: *const f32, n: usize) -> *const c_char;
    fn tinyasr_session_finish(session: *mut tinyasr_session) -> *const c_char;
    fn tinyasr_session_free(session: *mut tinyasr_session);
    fn tinyasr_file_new(
        model: *const tinyasr_models,
        pcm: *const f32,
        n: usize,
        langs: *const c_char,
        beam: u32,
    ) -> *mut tinyasr_file;
    fn tinyasr_file_lang(file: *const tinyasr_file) -> *const c_char;
    fn tinyasr_file_next(file: *mut tinyasr_file) -> *const c_char;
    fn tinyasr_file_free(file: *mut tinyasr_file);
}

struct Engine {
    models: *mut tinyasr_models,
    session: *mut tinyasr_session,
    languages: Vec<String>,
}

impl Default for Engine {
    fn default() -> Self {
        Self {
            models: ptr::null_mut(),
            session: ptr::null_mut(),
            languages: Vec::new(),
        }
    }
}

// The C API objects are accessed only while the global mutex is held. Android
// calls into this library from worker threads, never concurrently on one object.
unsafe impl Send for Engine {}

static ENGINE: OnceLock<Mutex<Engine>> = OnceLock::new();

fn engine() -> &'static Mutex<Engine> {
    ENGINE.get_or_init(|| Mutex::new(Engine::default()))
}

fn jstr(env: &mut JNIEnv<'_>, value: impl AsRef<str>) -> jstring {
    env.new_string(value.as_ref())
        .map(|s| s.into_raw())
        .unwrap_or(ptr::null_mut())
}

fn unzip(bytes: &[u8], label: &str) -> Result<Vec<u8>, String> {
    let mut decoder = GzDecoder::new(bytes);
    let mut output = Vec::new();
    decoder
        .read_to_end(&mut output)
        .map_err(|e| format!("Could not unpack {label}: {e}"))?;
    if output.is_empty() {
        return Err(format!("The embedded {label} file is empty"));
    }
    Ok(output)
}

unsafe fn c_string<'a>(value: *const c_char) -> &'a str {
    if value.is_null() {
        return "";
    }
    unsafe { CStr::from_ptr(value) }.to_str().unwrap_or("")
}

fn json_escape(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 2);
    out.push('"');
    for c in value.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativeLoadModels(
    mut env: JNIEnv,
    _this: JObject,
    asr_gzip: JByteArray,
    vad_gzip: JByteArray,
    para_gzip: JByteArray,
) -> jstring {
    let result = (|| -> Result<String, String> {
        // Keep the tinyasr Rust dependency linked into this cdylib. Its `c-api`
        // feature exports the C symbols declared below; referencing the Rust
        // crate also ensures Cargo includes that dependency during linking.
        let _tinyasr_api_version = tinyasr::version();
        {
            let state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
            if !state.models.is_null() {
                return Ok(format!(
                    "{{\"ready\":true,\"languages\":[{}]}}",
                    state.languages.iter().map(|l| json_escape(l)).collect::<Vec<_>>().join(",")
                ));
            }
        }
        let asr_compressed = env.convert_byte_array(&asr_gzip).map_err(|e| e.to_string())?;
        let vad_compressed = env.convert_byte_array(&vad_gzip).map_err(|e| e.to_string())?;
        let para_compressed = env.convert_byte_array(&para_gzip).map_err(|e| e.to_string())?;
        let asr = unzip(&asr_compressed, "Persian-English ASR model")?;
        let vad = unzip(&vad_compressed, "VAD model")?;
        let para = unzip(&para_compressed, "paragraph model").ok();
        drop(asr_compressed);
        drop(vad_compressed);
        drop(para_compressed);

        let mut error = [0 as c_char; 512];
        let model = unsafe {
            tinyasr_load(
                asr.as_ptr(), asr.len(),
                vad.as_ptr(), vad.len(),
                error.as_mut_ptr(), error.len(),
            )
        };
        if model.is_null() {
            let message = unsafe { CStr::from_ptr(error.as_ptr()) }.to_string_lossy().to_string();
            return Err(if message.is_empty() { "tinyasr could not load the embedded model".into() } else { message });
        }

        let count = unsafe { tinyasr_lang_count(model) };
        let mut languages = Vec::with_capacity(count as usize);
        for i in 0..count {
            let code = unsafe { c_string(tinyasr_lang(model, i)) }.to_lowercase();
            if !code.is_empty() {
                languages.push(code);
            }
        }
        if !languages.iter().any(|l| l == "fa") || !languages.iter().any(|l| l == "en") {
            unsafe { tinyasr_free(model) };
            return Err(format!(
                "The included model must contain both 'fa' and 'en'. Found: {}",
                languages.join(", ")
            ));
        }

        if let Some(para_bytes) = para.as_deref() {
            let mut para_error = [0 as c_char; 512];
            let ok = unsafe {
                tinyasr_set_para(model, para_bytes.as_ptr(), para_bytes.len(), para_error.as_mut_ptr(), para_error.len())
            };
            if ok == 0 {
                // Paragraph formatting is optional; recognition remains available.
            }
        }
        #[cfg(target_os = "android")]
        let worker_threads = 2;
        #[cfg(not(target_os = "android"))]
        let worker_threads = std::thread::available_parallelism()
            .map(|count| count.get().min(4) as u32)
            .unwrap_or(1);
        unsafe { tinyasr_set_threads(model, worker_threads) };

        let mut state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
        if !state.session.is_null() {
            unsafe { tinyasr_session_free(state.session) };
            state.session = ptr::null_mut();
        }
        if !state.models.is_null() {
            unsafe { tinyasr_free(state.models) };
        }
        state.models = model;
        state.languages = languages.clone();
        Ok(format!(
            "{{\"ready\":true,\"languages\":[{}]}}",
            languages.iter().map(|l| json_escape(l)).collect::<Vec<_>>().join(",")
        ))
    })();

    jstr(&mut env, result.unwrap_or_else(|e| format!("{{\"ready\":false,\"error\":{}}}", json_escape(&e))))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativeStartSession(
    mut env: JNIEnv,
    _this: JObject,
    language: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let language: String = env.get_string(&language).map_err(|e| e.to_string())?.into();
        let mut state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
        if state.models.is_null() {
            return Err("The speech model has not been loaded".into());
        }
        if !state.session.is_null() {
            unsafe { tinyasr_session_free(state.session) };
            state.session = ptr::null_mut();
        }
        let langs = CString::new(language.clone()).map_err(|e| e.to_string())?;
        let start = CString::new(if language == "en" { "en" } else { "fa" }).unwrap();
        let session = unsafe {
            tinyasr_session_new(state.models, langs.as_ptr(), start.as_ptr(), None, 2, 1)
        };
        if session.is_null() {
            return Err("Could not create an ASR session".into());
        }
        state.session = session;
        Ok("OK".into())
    })();
    jstr(&mut env, result.unwrap_or_else(|e| e))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativePushAudio(
    mut env: JNIEnv,
    _this: JObject,
    samples: JFloatArray,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let sample_count = env
            .get_array_length(&samples)
            .map_err(|e| e.to_string())? as usize;
        let mut pcm = vec![0.0_f32; sample_count];
        env.get_float_array_region(&samples, 0, &mut pcm)
            .map_err(|e| e.to_string())?;
        let state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
        if state.session.is_null() {
            return Err("No live recognition session is active".into());
        }
        let response = unsafe { tinyasr_session_push(state.session, pcm.as_ptr(), pcm.len()) };
        if response.is_null() {
            return Ok("[]".into());
        }
        Ok(unsafe { CStr::from_ptr(response) }.to_string_lossy().to_string())
    })();
    jstr(&mut env, result.unwrap_or_else(|e| format!("[{{\"type\":\"error\",\"message\":{}}}]", json_escape(&e))))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativeFinishSession(
    mut env: JNIEnv,
    _this: JObject,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let mut state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
        if state.session.is_null() {
            return Ok("[]".into());
        }
        let response = unsafe { tinyasr_session_finish(state.session) };
        let output = if response.is_null() {
            "[]".into()
        } else {
            unsafe { CStr::from_ptr(response) }.to_string_lossy().to_string()
        };
        unsafe { tinyasr_session_free(state.session) };
        state.session = ptr::null_mut();
        Ok(output)
    })();
    jstr(&mut env, result.unwrap_or_else(|e| format!("[{{\"type\":\"error\",\"message\":{}}}]", json_escape(&e))))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativeTranscribeFile(
    mut env: JNIEnv,
    _this: JObject,
    samples: JFloatArray,
    language: JString,
) -> jstring {
    let result = (|| -> Result<String, String> {
        let sample_count = env
            .get_array_length(&samples)
            .map_err(|e| e.to_string())? as usize;
        let mut pcm = vec![0.0_f32; sample_count];
        env.get_float_array_region(&samples, 0, &mut pcm)
            .map_err(|e| e.to_string())?;
        let language: String = env.get_string(&language).map_err(|e| e.to_string())?.into();
        let langs = CString::new(language).map_err(|e| e.to_string())?;
        let state = engine().lock().map_err(|_| "Native engine lock is poisoned".to_string())?;
        if state.models.is_null() {
            return Err("The speech model has not been loaded".into());
        }
        let file = unsafe { tinyasr_file_new(state.models, pcm.as_ptr(), pcm.len(), langs.as_ptr(), 2) };
        if file.is_null() {
            return Err("Could not prepare the audio file for transcription".into());
        }
        let lang = unsafe { c_string(tinyasr_file_lang(file)) }.to_string();
        let mut chunks = Vec::new();
        loop {
            let next = unsafe { tinyasr_file_next(file) };
            if next.is_null() { break; }
            chunks.push(unsafe { CStr::from_ptr(next) }.to_string_lossy().to_string());
        }
        unsafe { tinyasr_file_free(file) };
        Ok(format!(
            "{{\"language\":{},\"chunks\":[{}]}}",
            json_escape(&lang),
            chunks.join(",")
        ))
    })();
    jstr(&mut env, result.unwrap_or_else(|e| format!("{{\"error\":{}}}", json_escape(&e))))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_voxora_app_NativeBridge_nativeRelease(
    _env: JNIEnv,
    _this: JObject,
) {
    if let Ok(mut state) = engine().lock() {
        if !state.session.is_null() {
            unsafe { tinyasr_session_free(state.session) };
            state.session = ptr::null_mut();
        }
        if !state.models.is_null() {
            unsafe { tinyasr_free(state.models) };
            state.models = ptr::null_mut();
        }
        state.languages.clear();
    }
}
