//! Hides QA console windows (title contains \LadsQA\) from the desktop.
//! Runs in the interactive user's session from the task LadsQaConsoleHider.
#![windows_subsystem = "windows"]

use std::io::Write;
use std::{env, fs, path::PathBuf, thread, time::Duration};

type Hwnd = isize;

#[repr(C)]
#[derive(Default)]
struct SystemTime {
    year: u16,
    month: u16,
    day_of_week: u16,
    day: u16,
    hour: u16,
    minute: u16,
    second: u16,
    millis: u16,
}

#[link(name = "user32")]
extern "system" {
    fn EnumWindows(cb: unsafe extern "system" fn(Hwnd, isize) -> i32, l: isize) -> i32;
    fn IsWindowVisible(h: Hwnd) -> i32;
    fn GetClassNameW(h: Hwnd, buf: *mut u16, n: i32) -> i32;
    fn GetWindowTextW(h: Hwnd, buf: *mut u16, n: i32) -> i32;
    fn ShowWindow(h: Hwnd, cmd: i32) -> i32;
}

#[link(name = "kernel32")]
extern "system" {
    fn CreateMutexW(attr: *const u8, owner: i32, name: *const u16) -> isize;
    fn GetLastError() -> u32;
    fn GetLocalTime(t: *mut SystemTime);
}

const SW_HIDE: i32 = 0;
const ERROR_ALREADY_EXISTS: u32 = 183;
const LOG_CAP: u64 = 256 * 1024;

/// Only console hosts: never Explorer, the game window or other apps.
fn is_qa_console(class: &str, title: &str) -> bool {
    matches!(class, "CASCADIA_HOSTING_WINDOW_CLASS" | "ConsoleWindowClass")
        && title.to_ascii_lowercase().replace('/', "\\").contains("\\ladsqa\\")
}

fn text(h: Hwnd, get: unsafe extern "system" fn(Hwnd, *mut u16, i32) -> i32) -> String {
    let mut buf = [0u16; 512];
    let n = unsafe { get(h, buf.as_mut_ptr(), buf.len() as i32) };
    String::from_utf16_lossy(&buf[..n.max(0) as usize])
}

unsafe extern "system" fn visit(h: Hwnd, _: isize) -> i32 {
    if IsWindowVisible(h) != 0 {
        let class = text(h, GetClassNameW);
        let title = text(h, GetWindowTextW);
        if is_qa_console(&class, &title) {
            ShowWindow(h, SW_HIDE);
            log(&class, &title);
        }
    }
    1
}

fn log(class: &str, title: &str) {
    let Some(base) = env::var_os("LOCALAPPDATA") else { return };
    let dir = PathBuf::from(base).join("qa-console-hider");
    let path = dir.join("hidden.log");
    let _ = fs::create_dir_all(&dir);
    if fs::metadata(&path).is_ok_and(|m| m.len() > LOG_CAP) {
        let _ = fs::rename(&path, dir.join("hidden.log.old"));
    }
    let mut t = SystemTime::default();
    unsafe { GetLocalTime(&mut t) };
    if let Ok(mut f) = fs::OpenOptions::new().create(true).append(true).open(&path) {
        let _ = writeln!(
            f,
            "{:04}-{:02}-{:02} {:02}:{:02}:{:02}.{:03} hid [{class}] {title}",
            t.year, t.month, t.day, t.hour, t.minute, t.second, t.millis
        );
    }
}

fn main() {
    let name: Vec<u16> = "Local\\LadsQaConsoleHider\0".encode_utf16().collect();
    let mutex = unsafe { CreateMutexW(std::ptr::null(), 0, name.as_ptr()) };
    if mutex == 0 || unsafe { GetLastError() } == ERROR_ALREADY_EXISTS {
        return;
    }
    loop {
        unsafe { EnumWindows(visit, 0) };
        thread::sleep(Duration::from_millis(500));
    }
}

#[cfg(test)]
mod tests {
    use super::is_qa_console;

    #[test]
    fn matches_only_qa_consoles() {
        let wt = "CASCADIA_HOSTING_WINDOW_CLASS";
        assert!(is_qa_console(wt, r"C:\LadsQA\ryl\c2\jre\bin\java.exe"));
        assert!(is_qa_console("ConsoleWindowClass", "f:/ladsqa/x/cmd.exe"));
        assert!(!is_qa_console("CabinetWClass", r"C:\LadsQA\tools"));
        assert!(!is_qa_console(wt, r"C:\Users\Arash"));
        assert!(!is_qa_console("SDL_app", r"C:\LadsQA\game"));
    }
}
