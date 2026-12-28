//! Narrow JNI bridge for Android. All document validation and merging lives in Rust;
//! Kotlin owns the Android library lock and performs the final in-process apply.
use super::*;
use jni::{
    objects::{JObject, JString},
    sys::jstring,
    JNIEnv,
};
use std::panic::{catch_unwind, AssertUnwindSafe};

fn text(env: &mut JNIEnv, value: Result<String>) -> jstring {
    let json = match value {
        Ok(data) => format!(r#"{{"ok":true,"data":{data}}}"#),
        Err(error) => serde_json::json!({"ok":false,"error":error}).to_string(),
    };
    env.new_string(json)
        .map(JString::into_raw)
        .unwrap_or(std::ptr::null_mut())
}
fn string(env: &mut JNIEnv, value: &JString) -> Result<String> {
    env.get_string(value)
        .map(String::from)
        .map_err(|_| "无法读取同步参数。".to_string())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_celinium_app_SyncNative_nativePrepare(
    mut env: JNIEnv,
    _this: JObject,
    root: JString,
    temp: JString,
    connection: JString,
    options: JString,
) -> jstring {
    let call = catch_unwind(AssertUnwindSafe(|| -> Result<String> {
        let root = PathBuf::from(string(&mut env, &root)?);
        let temp = PathBuf::from(string(&mut env, &temp)?);
        let c: Connection =
            serde_json::from_str(&string(&mut env, &connection)?).map_err(|_| "连接参数无效。")?;
        let o: Options =
            serde_json::from_str(&string(&mut env, &options)?).map_err(|_| "同步选项无效。")?;
        let plan = prepare(&root, &temp, &c, o)?;
        serde_json::to_string(&plan).map_err(|_| "无法生成同步结果。".into())
    }));
    text(
        &mut env,
        call.unwrap_or_else(|_| Err("同步模块异常，请重新打开应用后再试。".into())),
    )
}
