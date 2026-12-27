/* SPDX-License-Identifier: GPL-2.0 WITH Linux-syscall-note */
#ifndef _UAPI_LINUX_DEBAI_WL_H
#define _UAPI_LINUX_DEBAI_WL_H

#include <linux/types.h>
#include <linux/ioctl.h>

#define VIRTIO_ID_DEBAI_WL 0xDEBA1001

#define DEBAI_WL_VERSION 2
#define DEBAI_WL_VERSION_EVENT 3
#define DEBAI_WL_MAX_SLOTS 64
#define DEBAI_WL_SLOT_STRIDE (1ULL << 32)
#define DEBAI_WL_CAP_EVENT_RELEASE (1ULL << 0)

struct debai_wl_slot {
	__u32 id;
	__u32 size;
	__u64 flags;
};

enum {
	DEBAI_WL_CMD_READ = 0,
	DEBAI_WL_CMD_WRITE = 1,
	DEBAI_WL_CMD_DESTROY = 2,
	DEBAI_WL_CMD_RELEASE_WAIT = 3,
	DEBAI_WL_CMD_RELEASE_ACK = 4,
};

struct debai_wl_send {
	__u32 cmd;
	__u32 flags;
	__u32 slot;
	__u32 size;
	__u64 seed;
	__u64 seq;
	__u64 hash;
	__u64 bytes;
	__u64 latency_ns;
	__s32 status;
	__u32 pad;
};

struct debai_wl_release {
	__u32 slot;
	__u32 pad;
	__u64 frame_seq;
};

struct debai_wl_stats {
	__u64 slots;
	__u64 sends;
	__u64 completions;
	__u64 timeouts;
	__u64 bytes;
};

struct debai_wl_caps {
	__u64 caps;
	__u32 version;
	__u32 pad;
};

#define DEBAI_WL_IOC_CREATE _IOWR('W', 1, struct debai_wl_slot)
#define DEBAI_WL_IOC_DESTROY _IOW('W', 2, struct debai_wl_slot)
#define DEBAI_WL_IOC_SEND _IOWR('W', 3, struct debai_wl_send)
#define DEBAI_WL_IOC_STATS _IOR('W', 4, struct debai_wl_stats)
#define DEBAI_WL_IOC_WAIT_RELEASE _IOR('W', 5, struct debai_wl_release)
#define DEBAI_WL_IOC_ACK_RELEASE _IOW('W', 6, struct debai_wl_release)
#define DEBAI_WL_IOC_GET_CAPS _IOR('W', 7, struct debai_wl_caps)
#define DEBAI_WL_IOC_DEQUEUE_RELEASE _IOR('W', 8, struct debai_wl_release)

#endif
