#!/usr/bin/env python3
"""Apply bounded RELEASE_WAIT diagnostics to the pinned DebAI vhost backend."""
from pathlib import Path
import sys

path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("reference/debai/host/vhost/src/main.rs")
source = path.read_text(encoding="utf-8")

def replace_once(old: str, new: str, label: str) -> None:
    global source
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one anchor, found {count}")
    source = source.replace(old, new, 1)

replace_once(
    "use std::sync::{Arc, Mutex};",
    "use std::sync::atomic::{AtomicU64, Ordering};\nuse std::sync::{Arc, Mutex};",
    "atomic imports",
)
replace_once(
    "const MAX_PENDING_RELEASES: usize = 128;",
    """const MAX_PENDING_RELEASES: usize = 128;
const RELEASE_DIAG_BURST: u64 = 32;
const RELEASE_DIAG_INTERVAL: u64 = 128;
static RELEASE_WAIT_RX_LOGS: AtomicU64 = AtomicU64::new(0);
static RELEASE_WAIT_TX_LOGS: AtomicU64 = AtomicU64::new(0);

fn release_diag_sample(count: u64) -> bool {
    count <= RELEASE_DIAG_BURST || count % RELEASE_DIAG_INTERVAL == 0
}""",
    "bounded diagnostic counters",
)
replace_once(
    """        if hdr.cmd == CMD_RELEASE_WAIT {
            let mut queue = self.release_queue.lock().unwrap();""",
    """        if hdr.cmd == CMD_RELEASE_WAIT {
            let count = RELEASE_WAIT_RX_LOGS.fetch_add(1, Ordering::Relaxed) + 1;
            let mut queue = self.release_queue.lock().unwrap();
            let pending = queue.len();
            if release_diag_sample(count) {
                eprintln!(
                    "debai-wl: release_wait_rx seq={} pending={} sample={} suppressed={}",
                    hdr.seq, pending, count, count.saturating_sub(RELEASE_DIAG_BURST)
                );
            }""",
    "RELEASE_WAIT receive log",
)
replace_once(
    "fn post_done(&self, event: &VringRwLock, done: &Done) -> io::Result<()> {",
    "fn post_done(&self, event: &VringRwLock, done: &Done) -> io::Result<bool> {",
    "post_done result contract",
)
replace_once(
    """        let (Some(chain), mem) = chain else {
            return Ok(());
        };""",
    """        let (Some(chain), mem) = chain else {
            return Ok(false);
        };""",
    "missing event descriptor",
)
replace_once(
    """        q.add_used(head, len).map_err(|e| io::Error::other(format!("{e:?}")))?;
        q.signal_used_queue()?;
        Ok(())
    }

    fn process_ctrl""",
    """        q.add_used(head, len).map_err(|e| io::Error::other(format!("{e:?}")))?;
        q.signal_used_queue()?;
        Ok(len == raw.len() as u32)
    }

    fn process_ctrl""",
    "post_done posted result",
)
replace_once(
    """            let done = if msg.is_empty() {
                Done::new(STATUS_MAGIC, 0)
            } else {
                self.handle_msg(&msg)
            };
            self.post_done(event, &done)?;
            let mut q = ctrl.get_mut();""",
    """            let release_wait_seq = Hdr::parse(&msg)
                .filter(|hdr| hdr.cmd == CMD_RELEASE_WAIT)
                .map(|hdr| hdr.seq);
            let done = if msg.is_empty() {
                Done::new(STATUS_MAGIC, 0)
            } else {
                self.handle_msg(&msg)
            };
            let post_result = self.post_done(event, &done);
            if let Some(seq) = release_wait_seq {
                let count = RELEASE_WAIT_TX_LOGS.fetch_add(1, Ordering::Relaxed) + 1;
                let posted = matches!(&post_result, Ok(true));
                let error = post_result.as_ref().err()
                    .map(|e| e.to_string())
                    .unwrap_or_else(|| "-".to_string());
                if release_diag_sample(count) {
                    eprintln!(
                        "debai-wl: release_wait_tx seq={} done_seq={} status={} posted={} error={} sample={} suppressed={}",
                        seq, done.seq, done.status, posted, error, count,
                        count.saturating_sub(RELEASE_DIAG_BURST)
                    );
                }
            }
            post_result?;
            let mut q = ctrl.get_mut();""",
    "RELEASE_WAIT response log",
)
path.write_text(source, encoding="utf-8")
print(f"patched {path}: bounded RELEASE_WAIT rx/tx diagnostics")
