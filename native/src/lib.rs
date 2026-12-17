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
