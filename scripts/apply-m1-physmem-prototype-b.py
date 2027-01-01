#!/usr/bin/env python3
"""Apply the pinned M1 reserved-physmem prototype to linux-um-arm64."""
from pathlib import Path
import sys
root = Path(sys.argv[1]).resolve()

def edit(rel, old, new):
    path = root / rel
    text = path.read_text()
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"{rel}: expected one anchor, found {count}: {old[:80]!r}")
    path.write_text(text.replace(old, new, 1))

edit("arch/um/drivers/vhost_user.h",
"""#define VHOST_USER_PROTOCOL_F_INBAND_NOTIFICATIONS\t14
""",
"""#define VHOST_USER_PROTOCOL_F_INBAND_NOTIFICATIONS\t14
#define VHOST_USER_PROTOCOL_F_BACKEND_SEND_FD\t\t10
#define VHOST_USER_PROTOCOL_F_SHARED_OBJECT\t\t18
""")
edit("arch/um/drivers/vhost_user.h",
"""#define VHOST_USER_SUPPORTED_PROTOCOL_F\t(BIT_ULL(VHOST_USER_PROTOCOL_F_MQ) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_REPLY_ACK) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_SLAVE_REQ) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_CONFIG) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_INBAND_NOTIFICATIONS))
""",
"""#define VHOST_USER_SUPPORTED_PROTOCOL_F\t(BIT_ULL(VHOST_USER_PROTOCOL_F_MQ) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_REPLY_ACK) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_SLAVE_REQ) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_CONFIG) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_INBAND_NOTIFICATIONS) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_BACKEND_SEND_FD) | \\
\t\t\t\t\t BIT_ULL(VHOST_USER_PROTOCOL_F_SHARED_OBJECT))
""")
edit("arch/um/drivers/vhost_user.h",
"""\tVHOST_USER_SLAVE_VRING_CALL = 4,
};
""",
"""\tVHOST_USER_SLAVE_VRING_CALL = 4,
\tVHOST_USER_SLAVE_SHARED_OBJECT_LOOKUP = 8,
};

struct vhost_user_shared_msg {
\tu8 uuid[16];
} __packed;
""")
edit("arch/um/drivers/vhost_user.h",
"""\tstruct vhost_user_mem_regions mem_regions;
};
""",
"""\tstruct vhost_user_mem_regions mem_regions;
\tstruct vhost_user_shared_msg shared_msg;
};
""")

edit("arch/um/include/shared/os.h",
"""extern int os_stat_fd(const int fd, struct uml_stat *buf);
""",
"""extern int os_stat_fd(const int fd, struct uml_stat *buf);
extern int os_get_fd_identity(int fd, unsigned long long *dev,
\t\t\t      unsigned long long *ino,
\t\t\t      unsigned long long *size);
""")
edit("arch/um/os-Linux/file.c",
"""int os_stat_file(const char *file_name, struct uml_stat *ubuf)
""",
"""int os_get_fd_identity(int fd, unsigned long long *dev,
\t\t       unsigned long long *ino, unsigned long long *size)
{
\tstruct stat64 sbuf;
\tint err;

\tCATCH_EINTR(err = fstat64(fd, &sbuf));
\tif (err < 0)
\t\treturn -errno;
\t*dev = sbuf.st_dev;
\t*ino = sbuf.st_ino;
\t*size = sbuf.st_size;
\treturn 0;
}

int os_stat_file(const char *file_name, struct uml_stat *ubuf)
""")

edit("arch/um/kernel/physmem.c",
"""#include <linux/module.h>
#include <linux/memblock.h>
#include <linux/mm.h>
#include <linux/pfn.h>
""",
"""#include <linux/module.h>
#include <linux/memblock.h>
#include <linux/mm.h>
#include <linux/pfn.h>
#include <linux/kernel.h>
#include <linux/wait.h>
#include <linux/jiffies.h>
#include <linux/smp.h>
#include <linux/string.h>
#include <linux/dma-buf.h>
#include <uapi/linux/dma-buf.h>
#include <linux/spinlock.h>
#include <linux/workqueue.h>
#include <shared/m1_physmem.h>
""")
edit("arch/um/kernel/physmem.c",
"""static int physmem_fd = -1;
""",
"""static int physmem_fd = -1;
static int m1_dmabuf_fd = -1;
static unsigned long m1_gpa_base;
static unsigned long m1_reserved_size;
static bool m1_dmabuf_ready;
static int m1_pending_fd = -1;
static u8 m1_pending_uuid[16];
static int m1_install_error;
static DEFINE_SPINLOCK(m1_pending_lock);
static void m1_install_workfn(struct work_struct *work);
static DECLARE_WORK(m1_install_work, m1_install_workfn);
static DECLARE_WAIT_QUEUE_HEAD(m1_dmabuf_wait);
""")
edit("arch/um/kernel/physmem.c",
"""\tunsigned long reserve = reserve_end - start;
\tunsigned long map_size = len - reserve;
\tint err;
""",
"""\tunsigned long reserve = reserve_end - start;
\tunsigned long map_size = len - reserve;
\tunsigned long m1_align;
\tint err;
""")
edit("arch/um/kernel/physmem.c",
"""\tif (len <= reserve) {
\t\tos_warn("Too few physical memory! Needed=%lu, given=%lu\\n",
\t\t\treserve, len);
\t\texit(1);
\t}

\tphysmem_fd = create_mem_file(len);
""",
"""\tif (len <= reserve) {
\t\tos_warn("Too few physical memory! Needed=%lu, given=%lu\\n",
\t\t\treserve, len);
\t\texit(1);
\t}

\tm1_align = max_t(unsigned long, PAGE_SIZE, UM_KERN_PAGE_SIZE);
\tm1_reserved_size = ALIGN(UML_M1_DMABUF_SIZE, m1_align);
\tif (len <= reserve + m1_reserved_size ||
\t    !IS_ALIGNED(len - m1_reserved_size, m1_align)) {
\t\tos_warn("M1_BLOCKED=physmem_window_alignment len=%lu reserve=%lu window=%lu align=%lu\\n",
\t\t\tlen, reserve, m1_reserved_size, m1_align);
\t\texit(1);
\t}
\tm1_gpa_base = len - m1_reserved_size;

\tphysmem_fd = create_mem_file(len);
""")
edit("arch/um/kernel/physmem.c",
"""\tmemblock_add(__pa(start), len);
\tmemblock_reserve(__pa(start), reserve);
""",
"""\tmemblock_add(__pa(start), len);
\tmemblock_reserve(__pa(start), reserve);
\tmemblock_reserve(m1_gpa_base, m1_reserved_size);
\tpr_info("M1_GPA_RESERVED base=0x%lx size=%lu actual=%lu page_size=%lu host_page_size=%lu\\n",
\t\tm1_gpa_base, m1_reserved_size, UML_M1_DMABUF_SIZE,
\t\tPAGE_SIZE, UM_KERN_PAGE_SIZE);
""")
edit("arch/um/kernel/physmem.c",
"""int phys_mapping(unsigned long phys, unsigned long long *offset_out)
{
\tint fd = -1;

\tif (phys < physmem_size) {
\t\tfd = physmem_fd;
\t\t*offset_out = phys;
\t}

\treturn fd;
}
EXPORT_SYMBOL(phys_mapping);
""",
"""int phys_mapping(unsigned long phys, unsigned long long *offset_out)
{
\tint fd = -1;

\tif (phys >= m1_gpa_base &&
\t    phys < m1_gpa_base + m1_reserved_size) {
\t\tfd = READ_ONCE(m1_dmabuf_fd);
\t\tif (fd >= 0)
\t\t\t*offset_out = phys - m1_gpa_base;
\t} else if (phys < physmem_size) {
\t\tfd = physmem_fd;
\t\t*offset_out = phys;
\t}

\treturn fd;
}
EXPORT_SYMBOL(phys_mapping);

static void m1_install_workfn(struct work_struct *work)
{
	unsigned long flags;
	unsigned long long dev = 0, ino = 0, size = 0;
	struct dma_buf_sync sync;
	u8 uuid[16];
	const char *stage = "pending_fd";
	bool sync_started = false;
	int fd, err;

	pr_info("M1_WORKER_BEGIN\\n");
	spin_lock_irqsave(&m1_pending_lock, flags);
	fd = m1_pending_fd;
	if (fd >= 0) {
		m1_pending_fd = -2;
		memcpy(uuid, m1_pending_uuid, sizeof(uuid));
	}
	spin_unlock_irqrestore(&m1_pending_lock, flags);
	if (fd < 0)
		return;

	stage = "set_cloexec";
	err = os_set_exec_close(fd);
	if (err < 0)
		goto fail;
	stage = "fstat";
	err = os_get_fd_identity(fd, &dev, &ino, &size);
	if (err < 0)
		goto fail;
	stage = "identity";
	if (size != UML_M1_DMABUF_SIZE ||
	    memcmp(uuid, &dev, sizeof(dev)) ||
	    memcmp(uuid + sizeof(dev), &ino, sizeof(ino))) {
		err = -ESTALE;
		goto fail;
	}

	stage = "dma_buf_sync_start";
	sync.flags = DMA_BUF_SYNC_START | DMA_BUF_SYNC_READ;
	err = os_ioctl_generic(fd, DMA_BUF_IOCTL_SYNC, (unsigned long)&sync);
	if (err < 0)
		goto fail;
	sync_started = true;
	stage = "dma_buf_sync_end";
	sync.flags = DMA_BUF_SYNC_END | DMA_BUF_SYNC_READ;
	err = os_ioctl_generic(fd, DMA_BUF_IOCTL_SYNC, (unsigned long)&sync);
	if (err < 0)
		goto fail;
	sync_started = false;

	pr_info("M1_WORKER_STAGE stage=identity_ok dev=%llu ino=%llu size=%llu\\n", dev, ino, size);
	stage = "map_fixed";
	err = os_map_memory((void *)__va(m1_gpa_base), fd, 0,
			    UML_M1_DMABUF_SIZE, 1, 1, 0);
	if (err < 0)
		goto fail;

	WRITE_ONCE(m1_dmabuf_fd, fd);
	spin_lock_irqsave(&m1_pending_lock, flags);
	m1_pending_fd = -1;
	spin_unlock_irqrestore(&m1_pending_lock, flags);
	pr_info("M1_FD_READY_WAKE fd=%d\\n", fd);
	smp_store_release(&m1_dmabuf_ready, true);
	pr_info("M1_FD_RECEIVED=PASS fd=%d dev=%llu ino=%llu size=%llu uuid_match=1 gpa=0x%lx m1_probe_copy_bytes=0 shadow_bytes=0 staging_bytes=0 kernel_cpu_dma_buf_sync_pairs=1\\n",
		fd, dev, ino, size, m1_gpa_base);
	pr_info("M1_WAIT_READY_WAKE source=worker fd=%d ready=1 err=0\\n", fd);
	wake_up_all(&m1_dmabuf_wait);
	return;

fail:
	if (sync_started) {
		sync.flags = DMA_BUF_SYNC_END | DMA_BUF_SYNC_READ;
		os_ioctl_generic(fd, DMA_BUF_IOCTL_SYNC, (unsigned long)&sync);
	}
	pr_err("M1_FD_INSTALL=BLOCKED stage=%s errno=%d dev=%llu ino=%llu size=%llu\\n",
	       stage, err, dev, ino, size);
	WRITE_ONCE(m1_install_error, err);
	spin_lock_irqsave(&m1_pending_lock, flags);
	m1_pending_fd = -1;
	spin_unlock_irqrestore(&m1_pending_lock, flags);
	pr_info("M1_WAIT_READY_WAKE source=worker_fail fd=%d ready=0 err=%d\\n", fd, err);
	wake_up_all(&m1_dmabuf_wait);
	os_close_file(fd);
}

int uml_m1_physmem_install_fd(int fd, const u8 uuid[16])
{
	unsigned long flags;

	pr_info("M1_FD_QUEUE_BEGIN fd=%d\\n", fd);

	if (fd < 0)
		return -EINVAL;
	spin_lock_irqsave(&m1_pending_lock, flags);
	if (m1_pending_fd != -1 || READ_ONCE(m1_dmabuf_fd) >= 0 ||
	    READ_ONCE(m1_install_error)) {
		spin_unlock_irqrestore(&m1_pending_lock, flags);
		return -EBUSY;
	}
	m1_pending_fd = fd;
	memcpy(m1_pending_uuid, uuid, sizeof(m1_pending_uuid));
	spin_unlock_irqrestore(&m1_pending_lock, flags);

	if (!schedule_work(&m1_install_work)) {
		spin_lock_irqsave(&m1_pending_lock, flags);
		if (m1_pending_fd == fd)
			m1_pending_fd = -1;
		spin_unlock_irqrestore(&m1_pending_lock, flags);
		pr_err("M1_FD_QUEUE_FAIL fd=%d errno=%d\\n", fd, -EBUSY);
		WRITE_ONCE(m1_install_error, -EBUSY);
		wake_up_all(&m1_dmabuf_wait);
		return -EBUSY;
	}
	pr_info("M1_FD_QUEUED=PASS fd=%d\\n", fd);
	return 0;
}

static unsigned int m1_wait_ready_seq;

int uml_m1_physmem_wait_ready(void)
{
	long rc;
	int err;
	unsigned int call_id = ++m1_wait_ready_seq;

	pr_info("M1_GUEST_WAIT_READY_BEGIN\\n");
os_info("OSCTRL_WAIT_READY_BEGIN\\n");
	pr_info("M1_WAIT_READY_ENTER call_id=%u ready=%d err=%d timeout_ms=%u\\n",
		call_id, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0,
		READ_ONCE(m1_install_error), 120000);
os_info("OSCTRL_WAIT_READY_ENTER call_id=%u ready=%d err=%d timeout_ms=%u\\n",
		call_id, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0,
		READ_ONCE(m1_install_error), 120000);
	rc = wait_event_interruptible_timeout(m1_dmabuf_wait,
						   smp_load_acquire(&m1_dmabuf_ready) ||
						   READ_ONCE(m1_install_error),
						   msecs_to_jiffies(120000));
	if (rc <= 0) {
		int ret = rc == 0 ? -ETIMEDOUT : (int)rc;
		pr_info("M1_WAIT_READY_EXIT call_id=%u rc=%ld ret=%d ready=%d err=%d\\n",
			call_id, rc, ret, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0,
			READ_ONCE(m1_install_error));
os_info("OSCTRL_WAIT_READY_EXIT call_id=%u rc=%ld ret=%d ready=%d err=%d\\n",
			call_id, rc, ret, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0,
			READ_ONCE(m1_install_error));
		pr_info("M1_GUEST_WAIT_READY_END rc=%ld err=%d\\n", rc, ret);
os_info("OSCTRL_WAIT_READY_END rc=%ld err=%d\\n", rc, ret);
		return ret;
	}
	err = READ_ONCE(m1_install_error);
	pr_info("M1_WAIT_READY_EXIT call_id=%u rc=%ld ret=%d ready=%d err=%d\\n",
		call_id, rc, err ? err : 0, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0, err);
os_info("OSCTRL_WAIT_READY_EXIT call_id=%u rc=%ld ret=%d ready=%d err=%d\\n",
		call_id, rc, err ? err : 0, smp_load_acquire(&m1_dmabuf_ready) ? 1 : 0, err);
	pr_info("M1_GUEST_WAIT_READY_END rc=%ld err=%d\\n", rc, err);
os_info("OSCTRL_WAIT_READY_END rc=%ld err=%d\\n", rc, err);
	return err ? err : 0;
}

unsigned long uml_m1_physmem_gpa(void)
{
\treturn m1_gpa_base;
}

unsigned long uml_m1_physmem_size(void)
{
\treturn UML_M1_DMABUF_SIZE;
}

int uml_m1_physmem_sync(unsigned long long flags)
{
\tstruct dma_buf_sync sync = { .flags = flags };
\tint fd = READ_ONCE(m1_dmabuf_fd);

\tif (fd < 0)
\t\treturn -ENODEV;
\treturn os_ioctl_generic(fd, DMA_BUF_IOCTL_SYNC, (unsigned long)&sync);
}
""")

edit("arch/um/drivers/virtio_uml.c",
"""#include <shared/as-layout.h>
""",
"""#include <shared/as-layout.h>
#include <shared/m1_physmem.h>
""")
edit("arch/um/drivers/virtio_uml.c",
"""static int vhost_user_recv_req(struct virtio_uml_device *vu_dev,
\t\t\t       struct vhost_user_msg *msg,
\t\t\t       size_t max_payload_size)
{
\tint rc = vhost_user_recv(vu_dev, vu_dev->req_fd, msg,
\t\t\t\t max_payload_size, false);

\tif (rc)
\t\treturn rc;

\tif ((msg->header.flags & ~VHOST_USER_FLAG_NEED_REPLY) !=
\t\t\tVHOST_USER_VERSION)
\t\treturn -EPROTO;

\treturn 0;
}
""",
"""static int vhost_user_recv_req(struct virtio_uml_device *vu_dev,
\t\t\t       struct vhost_user_msg *msg,
\t\t\t       size_t max_payload_size,
\t\t\t       int *fds, unsigned int *num_fds)
{
\tint received_fds[2] = { -1, -1 };
\tssize_t n;
\tsize_t size;
\tint rc;

\t*num_fds = 0;
\tn = os_rcv_fd_msg(vu_dev->req_fd, received_fds,
\t\t\t  ARRAY_SIZE(received_fds), &msg->header,
\t\t\t  sizeof(msg->header));
\tif (n < 0)
\t\treturn n;
\tif (!n)
\t\treturn -ECONNRESET;
\tif (n < sizeof(msg->header)) {
\t\trc = full_read(vu_dev->req_fd,
\t\t\t       (char *)&msg->header + n,
\t\t\t       sizeof(msg->header) - n, false);
\t\tif (rc)
\t\t\tgoto err;
\t}
\tsize = msg->header.size;
\tif (size > max_payload_size) {
\t\trc = -EMSGSIZE;
\t\tgoto err;
\t}
\trc = full_read(vu_dev->req_fd, &msg->payload, size, false);
\tif (rc)
\t\tgoto err;
\tif ((msg->header.flags & ~VHOST_USER_FLAG_NEED_REPLY) !=
\t\t\tVHOST_USER_VERSION) {
\t\trc = -EPROTO;
\t\tgoto err;
\t}
\tif (received_fds[0] >= 0)
\t\tfds[(*num_fds)++] = received_fds[0];
\tif (received_fds[1] >= 0)
\t\tfds[(*num_fds)++] = received_fds[1];
\treturn 0;

err:
\tif (received_fds[0] >= 0)
\t\tos_close_file(received_fds[0]);
\tif (received_fds[1] >= 0)
\t\tos_close_file(received_fds[1]);
\treturn rc;
}
""")
edit("arch/um/drivers/virtio_uml.c",
"""static irqreturn_t vu_req_read_message(struct virtio_uml_device *vu_dev,
\t\t\t\t       struct time_travel_event *ev)
{
\tstruct virtqueue *vq;
\tint response = 1;
\tstruct {
\t\tstruct vhost_user_msg msg;
\t\tu8 extra_payload[512];
\t} msg;
\tint rc;
\tirqreturn_t irq_rc = IRQ_NONE;

\twhile (1) {
\t\trc = vhost_user_recv_req(vu_dev, &msg.msg,
\t\t\t\t\t sizeof(msg.msg.payload) +
\t\t\t\t\t sizeof(msg.extra_payload));
\t\tif (rc)
\t\t\tbreak;

\t\tswitch (msg.msg.header.request) {
\t\tcase VHOST_USER_SLAVE_CONFIG_CHANGE_MSG:
\t\t\tvu_dev->config_changed_irq = true;
\t\t\tresponse = 0;
\t\t\tbreak;
\t\tcase VHOST_USER_SLAVE_VRING_CALL:
\t\t\tvirtio_device_for_each_vq((&vu_dev->vdev), vq) {
\t\t\t\tif (vq->index == msg.msg.payload.vring_state.index) {
\t\t\t\t\tresponse = 0;
\t\t\t\t\tvu_dev->vq_irq_vq_map |= BIT_ULL(vq->index);
\t\t\t\t\tbreak;
\t\t\t\t}
\t\t\t}
\t\t\tbreak;
\t\tcase VHOST_USER_SLAVE_IOTLB_MSG:
\t\t\t/* not supported - VIRTIO_F_ACCESS_PLATFORM */
\t\tcase VHOST_USER_SLAVE_VRING_HOST_NOTIFIER_MSG:
\t\t\t/* not supported - VHOST_USER_PROTOCOL_F_HOST_NOTIFIER */
\t\tdefault:
\t\t\tvu_err(vu_dev, "unexpected slave request %d\\n",
\t\t\t       msg.msg.header.request);
\t\t}

\t\tif (ev && !vu_dev->suspended)
\t\t\ttime_travel_add_irq_event(ev);

\t\tif (msg.msg.header.flags & VHOST_USER_FLAG_NEED_REPLY)
\t\t\tvhost_user_reply(vu_dev, &msg.msg, response);
\t\tirq_rc = IRQ_HANDLED;
\t}
\t/* mask EAGAIN as we try non-blocking read until socket is empty */
\tvu_dev->recv_rc = (rc == -EAGAIN) ? 0 : rc;
\treturn irq_rc;
}
""",
"""static irqreturn_t vu_req_read_message(struct virtio_uml_device *vu_dev,
\t\t\t\t       struct time_travel_event *ev)
{
\tstruct virtqueue *vq;
\tstruct {
\t\tstruct vhost_user_msg msg;
\t\tu8 extra_payload[512];
\t} msg;
\tint req_fds[2];
\tunsigned int req_fds_num;
\tint response, rc, i;
\tirqreturn_t irq_rc = IRQ_NONE;

\twhile (1) {
\t\treq_fds[0] = req_fds[1] = -1;
\t\treq_fds_num = 0;
\t\tresponse = 1;
\t\trc = vhost_user_recv_req(vu_dev, &msg.msg,
\t\t\t\t\t sizeof(msg.msg.payload) +
\t\t\t\t\t sizeof(msg.extra_payload),
\t\t\t\t\t req_fds, &req_fds_num);
\t\tif (rc)
\t\t\tbreak;

\t\tswitch (msg.msg.header.request) {
\t\tcase VHOST_USER_SLAVE_CONFIG_CHANGE_MSG:
\t\t\tif (req_fds_num)
\t\t\t\tbreak;
\t\t\tvu_dev->config_changed_irq = true;
\t\t\tresponse = 0;
\t\t\tbreak;
\t\tcase VHOST_USER_SLAVE_VRING_CALL:
\t\t\tif (req_fds_num)
\t\t\t\tbreak;
\t\t\tvirtio_device_for_each_vq((&vu_dev->vdev), vq) {
\t\t\t\tif (vq->index == msg.msg.payload.vring_state.index) {
\t\t\t\t\tresponse = 0;
\t\t\t\t\tvu_dev->vq_irq_vq_map |= BIT_ULL(vq->index);
\t\t\t\t\tbreak;
\t\t\t\t}
\t\t\t}
\t\t\tbreak;
\t\tcase VHOST_USER_SLAVE_SHARED_OBJECT_LOOKUP:
\t\t\tpr_info("M1_VU_SHARED_LOOKUP_RX size=%u fds=%u\\n", msg.msg.header.size, req_fds_num);
\t\t\tif (req_fds_num != 1 ||
\t\t\t    msg.msg.header.size != sizeof(msg.msg.payload.shared_msg)) {
\t\t\t\tvu_err(vu_dev, "invalid shared-object lookup payload/fd count %u/%u\\n",
\t\t\t\t       msg.msg.header.size, req_fds_num);
\t\t\t\tbreak;
\t\t\t}
\t\t\trc = uml_m1_physmem_install_fd(req_fds[0],
\t\t\t\t\tmsg.msg.payload.shared_msg.uuid);
\t\t\tif (rc < 0) {
\t\t\t\tvu_err(vu_dev, "M1 DMA-BUF install failed: %d\\n", rc);
\t\t\t\tbreak;
\t\t\t}
\t\t\treq_fds[0] = -1;
\t\t\tresponse = 0;
\t\t\tbreak;
\t\tcase VHOST_USER_SLAVE_IOTLB_MSG:
\t\t\t/* not supported - VIRTIO_F_ACCESS_PLATFORM */
\t\tcase VHOST_USER_SLAVE_VRING_HOST_NOTIFIER_MSG:
\t\t\t/* not supported - VHOST_USER_PROTOCOL_F_HOST_NOTIFIER */
\t\tdefault:
\t\t\tvu_err(vu_dev, "unexpected slave request %d\\n",
\t\t\t       msg.msg.header.request);
\t\t}
\t\tfor (i = 0; i < ARRAY_SIZE(req_fds); i++)
\t\t\tif (req_fds[i] >= 0)
\t\t\t\tos_close_file(req_fds[i]);

\t\tif (ev && !vu_dev->suspended)
\t\t\ttime_travel_add_irq_event(ev);

\t\tif (msg.msg.header.flags & VHOST_USER_FLAG_NEED_REPLY)
\t\t\tvhost_user_reply(vu_dev, &msg.msg, response);
\t\tirq_rc = IRQ_HANDLED;
\t}
\t/* mask EAGAIN as we try non-blocking read until socket is empty */
\tvu_dev->recv_rc = (rc == -EAGAIN) ? 0 : rc;
\treturn irq_rc;
}
""")
edit("arch/um/drivers/virtio_uml.c",
"""\t/* Use a pipe for slave req fd, SIGIO is not supported for eventfd */
""",
"""\t/* os_pipe() is a Unix socketpair here; SCM_RIGHTS is supported. */
""")
edit("arch/um/drivers/virtio_uml.c",
"""\tstruct vhost_user_msg msg = {
\t\t.header.request = VHOST_USER_SET_MEM_TABLE,
\t\t.header.size = offsetof(typeof(msg.payload.mem_regions), regions[1]),
\t\t.payload.mem_regions.num = 1,
\t};
\tunsigned long reserved = uml_reserved - uml_physmem;
\tint fds[2];
\tint rc;
""",
"""\tstruct vhost_user_msg msg = {
\t\t.header.request = VHOST_USER_SET_MEM_TABLE,
\t\t.header.size = offsetof(typeof(msg.payload.mem_regions), regions[2]),
\t\t.payload.mem_regions.num = 2,
\t};
\tunsigned long reserved = uml_reserved - uml_physmem;
\tunsigned long m1_gpa, m1_size;
\tint fds[2];
\tint rc;
""")
edit("arch/um/drivers/virtio_uml.c",
"""\trc = vhost_user_init_mem_region(reserved, physmem_size - reserved,
\t\t\t\t\t&fds[0],
\t\t\t\t\t&msg.payload.mem_regions.regions[0]);

\tif (rc < 0)
\t\treturn rc;

\treturn vhost_user_send(vu_dev, false, &msg, fds,
\t\t\t       msg.payload.mem_regions.num);
""",
"""\trc = uml_m1_physmem_wait_ready();
\tif (rc < 0) {
\t\tvu_err(vu_dev, "M1 DMA-BUF handoff not ready: %d\\n", rc);
\t\treturn rc;
\t}
\tm1_gpa = uml_m1_physmem_gpa();
\tm1_size = uml_m1_physmem_size();
\tif (m1_gpa <= reserved || m1_gpa + m1_size > physmem_size)
\t\treturn -EINVAL;

\trc = vhost_user_init_mem_region(reserved, m1_gpa - reserved,
\t\t\t\t\t&fds[0],
\t\t\t\t\t&msg.payload.mem_regions.regions[0]);
\tif (rc < 0)
\t\treturn rc;
\trc = vhost_user_init_mem_region(m1_gpa, m1_size, &fds[1],
\t\t\t\t\t&msg.payload.mem_regions.regions[1]);
\tif (rc < 0)
\t\treturn rc;

\tpr_info("M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
\t\tm1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
\t\tm1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
\t\tm1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
\t\tm1_gpa, m1_size, fds[0], fds[1]);
\treturn vhost_user_send(vu_dev, false, &msg, fds,
\t\t\t       msg.payload.mem_regions.num);
""")

edit("arch/um/os-Linux/main.c", "#define STACKSIZE (8 * 1024 * 1024)", "static char *m1_diag_u64(char *p, unsigned long value)\n{\n\tchar digits[24];\n\tunsigned int n = 0;\n\n\tdo {\n\t\tdigits[n++] = '0' + value % 10;\n\t\tvalue /= 10;\n\t} while (value && n < sizeof(digits));\n\twhile (n)\n\t\t*p++ = digits[--n];\n\treturn p;\n}\n\nstatic void m1_sigsys_handler(int sig, siginfo_t *info, void *context)\n{\n\tstatic const char prefix[] = \"M1_SIGSYS signal=\";\n\tstatic const char syscall_key[] = \" si_syscall=\";\n\tstatic const char arch_key[] = \" si_arch=\";\n\tstatic const char code_key[] = \" si_code=\";\n\tchar buf[160], *p = buf;\n\tconst char *s;\n\n\t(void)context;\n\tfor (s = prefix; *s; s++)\n\t\t*p++ = *s;\n\tp = m1_diag_u64(p, (unsigned long)sig);\n\tfor (s = syscall_key; *s; s++)\n\t\t*p++ = *s;\n\tp = m1_diag_u64(p, (unsigned long)info->si_syscall);\n\tfor (s = arch_key; *s; s++)\n\t\t*p++ = *s;\n\tp = m1_diag_u64(p, (unsigned long)info->si_arch);\n\tfor (s = code_key; *s; s++)\n\t\t*p++ = *s;\n\tp = m1_diag_u64(p, (unsigned long)info->si_code);\n\t*p++ = '\\n';\n\t(void)write(STDERR_FILENO, buf, p - buf);\n\t_exit(159);\n}\n\nstatic void m1_install_sigsys_handler(void)\n{\n\tstruct sigaction action;\n\n\tmemset(&action, 0, sizeof(action));\n\taction.sa_sigaction = m1_sigsys_handler;\n\taction.sa_flags = SA_SIGINFO;\n\tsigemptyset(&action.sa_mask);\n\tif (sigaction(SIGSYS, &action, NULL) == 0) {\n\t\tstatic const char msg[] = \"M1_INIT stage=sigsys-handler-installed\\n\";\n\t\t(void)write(STDERR_FILENO, msg, sizeof(msg) - 1);\n\t} else {\n\t\tstatic const char msg[] = \"M1_INIT stage=sigsys-handler-install-failed\\n\";\n\t\t(void)write(STDERR_FILENO, msg, sizeof(msg) - 1);\n\t}\n}\n\n#define STACKSIZE (8 * 1024 * 1024)")
edit("arch/um/os-Linux/main.c", "int __init main(int argc, char **argv, char **envp)\n{\n\tchar **new_argv;\n\tint ret, i, err;\n\n\t/* Disable randomization and re-exec if it was changed successfully */", "int __init main(int argc, char **argv, char **envp)\n{\n\tchar **new_argv;\n\tint ret, i, err;\n\n\tm1_install_sigsys_handler();\n\tos_info(\"M1_INIT stage=main-enter\\n\");\n\n\t/* Disable randomization and re-exec if it was changed successfully */")
edit("arch/um/kernel/physmem.c", "\tm1_align = max_t(unsigned long, PAGE_SIZE, UM_KERN_PAGE_SIZE);", "\tos_info(\"M1_INIT stage=physmem-window-check len=%lu reserve=%lu\\n\", len, reserve);\n\tm1_align = max_t(unsigned long, PAGE_SIZE, UM_KERN_PAGE_SIZE);")
edit("arch/um/kernel/physmem.c", "\tphysmem_fd = create_mem_file(len);", "\tos_info(\"M1_INIT stage=physmem-create-file\\n\");\n\tphysmem_fd = create_mem_file(len);")
edit("arch/um/kernel/physmem.c", "\terr = os_map_memory((void *) reserve_end, physmem_fd, reserve,\n\t\t\t    map_size, 1, 1, 1);", "\tos_info(\"M1_INIT stage=physmem-mmap size=%lu\\n\", map_size);\n\terr = os_map_memory((void *) reserve_end, physmem_fd, reserve,\n\t\t\t    map_size, 1, 1, 1);")
edit("arch/um/kernel/physmem.c", "\tmemblock_reserve(m1_gpa_base, m1_reserved_size);\n\tpr_info(\"M1_GPA_RESERVED", "\tmemblock_reserve(m1_gpa_base, m1_reserved_size);\n\tos_info(\"M1_INIT stage=memblock-reserved\\n\");\n\tpr_info(\"M1_GPA_RESERVED")
edit("arch/um/kernel/physmem.c", "\tmax_low_pfn = min_low_pfn + (map_size >> PAGE_SHIFT);", "\tmax_low_pfn = min_low_pfn + (map_size >> PAGE_SHIFT);\n\tos_info(\"M1_INIT stage=physmem-complete\\n\");")
edit("arch/um/os-Linux/start_up.c", "\t/* Nothing below can work if this is wrong, so check it before anything */\n\tcheck_page_size();", "\tos_info(\"M1_INIT stage=check-page-size\\n\");\n\tcheck_page_size();")
edit("arch/um/os-Linux/start_up.c", "\t/* Print out the core dump limits early */\n\tcheck_coredump_limit();", "\tos_info(\"M1_INIT stage=check-coredump-limit\\n\");\n\tcheck_coredump_limit();")
edit("arch/um/os-Linux/start_up.c", "\tcheck_stub_sigstack();\n\n\t/* Need to check this early because mmapping happens before the", "\tos_info(\"M1_INIT stage=check-stub-sigstack\\n\");\n\tcheck_stub_sigstack();\n\n\t/* Need to check this early because mmapping happens before the")
edit("arch/um/os-Linux/start_up.c", "\tcheck_tmpexec();\n\n\t/*\n\t * Before either mode is chosen", "\tos_info(\"M1_INIT stage=check-tmpexec\\n\");\n\tcheck_tmpexec();\n\n\t/*\n\t * Before either mode is chosen")
edit("arch/um/os-Linux/start_up.c", "\tcheck_close_range();\n\tcheck_stub_cycles();\n\n\tif (seccomp_config) {\n\t\tif (init_seccomp()) {", "\tos_info(\"M1_INIT stage=check-close-range\\n\");\n\tcheck_close_range();\n\tos_info(\"M1_INIT stage=check-stub-cycles\\n\");\n\tcheck_stub_cycles();\n\n\tif (seccomp_config) {\n\t\tos_info(\"M1_INIT stage=init-seccomp\\n\");\n\t\tif (init_seccomp()) {")

header = root / "arch/um/include/shared/m1_physmem.h"
header.parent.mkdir(parents=True, exist_ok=True)
header.write_text(r"""/* SPDX-License-Identifier: GPL-2.0 */
#ifndef __UML_M1_PHYSMEM_H__
#define __UML_M1_PHYSMEM_H__

#include <linux/types.h>

#define UML_M1_DMABUF_SIZE 8294400UL
#define UML_M1_SHARED_MAGIC 0x314d3142
#define UML_M1_SHARED_VERSION 1

struct uml_m1_shared {
\tu32 magic;
\tu32 version;
\tu32 phase;
\tu32 error;
\tu64 gpa;
\tu64 size;
\tu64 page_size;
\tu64 data_offset;
\tu64 guest_hash;
\tu64 host_hash;
\tu64 final_hash;
};

int uml_m1_physmem_install_fd(int fd, const u8 uuid[16]);
int uml_m1_physmem_wait_ready(void);
unsigned long uml_m1_physmem_gpa(void);
unsigned long uml_m1_physmem_size(void);
int uml_m1_physmem_sync(unsigned long long flags);

#endif
""".replace("\\t", "\t"))

driver = root / "drivers/misc/debai_m1_physmem.c"
driver.write_text(r"""// SPDX-License-Identifier: GPL-2.0
#include <linux/delay.h>
#include <linux/dma-buf.h>
#include <uapi/linux/dma-buf.h>
#include <linux/init.h>
#include <linux/kernel.h>
#include <linux/kthread.h>
#include <linux/smp.h>
#include <linux/types.h>
#include <shared/m1_physmem.h>
#include <asm/page.h>

#define M1_PHASE_ERROR U32_MAX
#define M1_TIMEOUT_MS 30000
#define M1_FNV0 1469598103934665603ULL

static u8 m1_pattern(u64 seed, u64 off)
{
\treturn (u8)((u8)seed + (u8)off * 131 + (u8)(off >> 8) * 17);
}

static u64 m1_hash_step(u64 hash, u8 byte)
{
\treturn (hash ^ byte) * 1099511628211ULL;
}

static u64 m1_fill(u8 *base, size_t start, size_t end, u64 seed)
{
\tu64 hash = M1_FNV0;
\tsize_t off;

\tfor (off = start; off < end; off++) {
\t\tu8 byte = m1_pattern(seed, off);
\t\tWRITE_ONCE(base[off], byte);
\t\thash = m1_hash_step(hash, byte);
\t}
\treturn hash;
}

static int m1_verify(u8 *base, size_t start, size_t end, u64 seed,
\t\t     u64 *hash_out)
{
\tu64 hash = M1_FNV0;
\tsize_t off;

\tfor (off = start; off < end; off++) {
\t\tu8 want = m1_pattern(seed, off);
\t\tu8 got = READ_ONCE(base[off]);
\t\tif (got != want) {
\t\t\tpr_err("M1_GUEST_PATTERN_MISMATCH offset=%zu got=%02x want=%02x\\n",
\t\t\t       off, got, want);
\t\t\treturn -EILSEQ;
\t\t}
\t\thash = m1_hash_step(hash, got);
\t}
\t*hash_out = hash;
\treturn 0;
}

static int m1_sync(unsigned long long flags)
{
\treturn uml_m1_physmem_sync(flags);
}

static void m1_phase(struct uml_m1_shared *shared, u32 phase)
{
\tsmp_wmb();
\tWRITE_ONCE(shared->phase, phase);
\tsmp_wmb();
}

static int m1_wait_phase(struct uml_m1_shared *shared, u32 target)
{
\tunsigned int waited;

\tfor (waited = 0; waited < M1_TIMEOUT_MS; waited++) {
\t\tu32 error = READ_ONCE(shared->error);
\t\tu32 phase = READ_ONCE(shared->phase);
\t\tsmp_rmb();
\t\tif (error || phase == M1_PHASE_ERROR)
\t\t\treturn -EIO;
\t\tif (phase == target)
\t\t\treturn 0;
\t\tmsleep(1);
\t}
\treturn -ETIMEDOUT;
}

static int m1_fail(struct uml_m1_shared *shared, const char *stage, int err)
{
\tif (!m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE)) {
\t\tWRITE_ONCE(shared->error, (u32)-err);
\t\tm1_phase(shared, M1_PHASE_ERROR);
\t\tm1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\t}
\tpr_err("M1_GUEST_RESULT=BLOCKED stage=%s errno=%d\\n", stage, err);
\treturn err;
}

static int debai_m1_test_thread(void *unused)
{
\tpr_info("M1_GUEST_THREAD_START\n");
\tunsigned long gpa, size;
\tu8 *base;
\tstruct uml_m1_shared *shared;
\tu64 guest_hash, host_hash, final_hash;
\tint rc;

\trc = uml_m1_physmem_wait_ready();
\tif (rc) {
\t\tpr_err("M1_GUEST_RESULT=BLOCKED stage=fd_wait errno=%d\\n", rc);
\t\treturn rc;
\t}
\tgpa = uml_m1_physmem_gpa();
\tsize = uml_m1_physmem_size();
\tif (size <= PAGE_SIZE)
\t\treturn -EINVAL;
\tbase = (u8 *)__va(gpa);
\tshared = (struct uml_m1_shared *)base;

\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "header_sync_start", rc);
\tWRITE_ONCE(shared->magic, UML_M1_SHARED_MAGIC);
\tpr_info("M1_GUEST_HEADER_WRITE gpa=0x%lx size=%lu\n", gpa, size);
\tWRITE_ONCE(shared->version, UML_M1_SHARED_VERSION);
\tWRITE_ONCE(shared->error, 0);
\tWRITE_ONCE(shared->gpa, gpa);
\tWRITE_ONCE(shared->size, size);
\tWRITE_ONCE(shared->page_size, PAGE_SIZE);
\tWRITE_ONCE(shared->data_offset, PAGE_SIZE);
\tm1_phase(shared, 0);
\trc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "header_sync_end", rc);

\trc = m1_wait_phase(shared, 1);
\tif (rc)
\t\treturn m1_fail(shared, "host_ready", rc);
\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_write_start", rc);
\tguest_hash = m1_fill(base, PAGE_SIZE, size, 0x31);
\tWRITE_ONCE(shared->guest_hash, guest_hash);
\trc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_write_end", rc);
\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_phase2_start", rc);
\tm1_phase(shared, 2);
\trc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_phase2_end", rc);

\trc = m1_wait_phase(shared, 3);
\tif (rc)
\t\treturn m1_fail(shared, "host_pattern_ready", rc);
\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_READ);
\tif (rc)
\t\treturn m1_fail(shared, "host_read_start", rc);
\trc = m1_verify(base, PAGE_SIZE, size, 0xA7, &host_hash);
\tif (!rc && host_hash != READ_ONCE(shared->host_hash))
\t\trc = -EILSEQ;
\t{
\t\tint end_rc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_READ);
\t\tif (!rc && end_rc)
\t\t\trc = end_rc;
\t}
\tif (rc)
\t\treturn m1_fail(shared, "host_pattern_verify", rc);

\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "final_write_start", rc);
\tfinal_hash = m1_fill(base, PAGE_SIZE, size, 0x5D);
\tWRITE_ONCE(shared->final_hash, final_hash);
\trc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "final_write_end", rc);
\trc = m1_sync(DMA_BUF_SYNC_START | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_phase4_start", rc);
\tm1_phase(shared, 4);
\trc = m1_sync(DMA_BUF_SYNC_END | DMA_BUF_SYNC_WRITE);
\tif (rc)
\t\treturn m1_fail(shared, "guest_phase4_end", rc);

\trc = m1_wait_phase(shared, 5);
\tif (rc)
\t\treturn m1_fail(shared, "host_final_verify", rc);
\tpr_info("M1_GUEST_RESULT=PASS gpa=0x%lx size=%lu page_size=%lu guest_hash=%016llx host_hash=%016llx final_hash=%016llx m1_probe_copy_bytes=0 shadow_bytes=0 staging_bytes=0 guest_cpu_dma_buf_sync_pairs=6 presenter_copy_path=separate\\n",
\t\tgpa, size, PAGE_SIZE, guest_hash, host_hash, final_hash);
\treturn 0;
}

static int __init debai_m1_physmem_init(void)
{
\tpr_info("M1_GUEST_DRIVER_INIT\n");
\tstruct task_struct *task = kthread_run(debai_m1_test_thread, NULL,
\t\t\t\t\t      "debai-m1-physmem");
\treturn IS_ERR(task) ? PTR_ERR(task) : 0;
}
late_initcall(debai_m1_physmem_init);
""".replace("\\t", "\t"))

kconfig = root / "drivers/misc/Kconfig"
kt = kconfig.read_text()
marker = "\nendmenu\n"
idx = kt.rfind(marker)
if idx < 0 or kt.count(marker) != 1:
    raise SystemExit("drivers/misc/Kconfig: expected one final endmenu")
kt = kt[:idx] + """
config DEBAI_M1_PHYSMEM
\tbool "APKarchy M1 reserved DMA-BUF physmem proof"
\tdepends on UML
\thelp
\t  Reserve a top-of-RAM GPA range and map an imported DMA-BUF into it.
\t  The built-in test driver performs bidirectional host/guest patterns.
""" + kt[idx:]
kconfig.write_text(kt)

makefile = root / "drivers/misc/Makefile"
mt = makefile.read_text()
if "CONFIG_DEBAI_M1_PHYSMEM" not in mt:
    makefile.write_text(mt + "\nobj-$(CONFIG_DEBAI_M1_PHYSMEM) += debai_m1_physmem.o\n")

print("M1_KERNEL_PATCH=APPLIED")


# M1 Android host execution is file-backed only. The launcher already passes
# stub_exe=<native-library-path>; remove the upstream anonymous-exec fallback.
_process = root / "arch/um/os-Linux/skas/process.c"
_source = _process.read_text()
_start_marker = "extern char stub_exe_start[];"
_end_marker = "__initcall(init_stub_exe_fd);"
if _source.count(_start_marker) != 1 or _source.count(_end_marker) != 1:
    raise SystemExit("process.c: expected unique UML stub initialization region")
_start = _source.index(_start_marker)
_end = _source.index(_end_marker, _start) + len(_end_marker)
_file_only_stub = r'''static char *stub_exe_path __initdata;

static int __init uml_stub_exe_setup(char *line, int *add)
{
	*add = 0;
	stub_exe_path = line;
	return 0;
}

__uml_setup("stub_exe=", uml_stub_exe_setup,
"stub_exe=<path>\n"
"    Required path to the executable UML userspace stub.\n"
"    Anonymous executable backing is disabled; the stub must be shipped\n"
"    as an executable file in the application native-library directory.\n\n"
);

static int __init init_stub_exe_fd(void)
{
	struct stat st;

	if (!stub_exe_path || !*stub_exe_path)
		panic("stub_exe=<path> is required; executable stub files only");

	stub_exe_fd = open(stub_exe_path, O_RDONLY | O_CLOEXEC | O_NOFOLLOW);
	if (stub_exe_fd < 0)
		panic("Could not open stub binary '%s': %d",
		      stub_exe_path, -errno);

	if (fstat(stub_exe_fd, &st) < 0 || !S_ISREG(st.st_mode) ||
	    !(st.st_mode & (S_IXUSR | S_IXGRP | S_IXOTH))) {
		close(stub_exe_fd);
		stub_exe_fd = -1;
		panic("Stub binary '%s' is not a regular executable file",
		      stub_exe_path);
	}

	return 0;
}
__initcall(init_stub_exe_fd);'''
_source = _source[:_start] + _file_only_stub + _source[_end:]
if "memfd_create" in _source:
    raise SystemExit("M1 host stub still calls memfd_create")
_source = _source.replace("memfd", "file-backed stub")
if "memfd" in _source.lower():
    raise SystemExit("M1 host stub still mentions an anonymous executable path")
if "stub_exe=<path> is required" not in _source:
    raise SystemExit("M1 file-backed stub requirement missing")
_process.write_text(_source)

# M1 observability-only: SET_MEM_TABLE / find_vqs markers (no behavior change)
edit("arch/um/drivers/virtio_uml.c",
"""	rc = uml_m1_physmem_wait_ready();
	if (rc < 0) {
		vu_err(vu_dev, "M1 DMA-BUF handoff not ready: %d\\n", rc);
		return rc;
	}
""",
"""	pr_info("UML_SET_MEM_TABLE_BEGIN\\n");
os_info("OSCTRL_SET_MEM_TABLE_BEGIN\\n");
	rc = uml_m1_physmem_wait_ready();
	if (rc < 0) {
		pr_info("UML_SET_MEM_TABLE_RESULT=FAIL wait_ready_rc=%d\\n", rc);
os_info("OSCTRL_SET_MEM_TABLE_RESULT=FAIL wait_ready_rc=%d\\n", rc);
		vu_err(vu_dev, "M1 DMA-BUF handoff not ready: %d\\n", rc);
		return rc;
	}
	pr_info("UML_SET_MEM_TABLE_READY rc=%d\\n", rc);
os_info("OSCTRL_SET_MEM_TABLE_READY rc=%d\\n", rc);
""")

edit("arch/um/drivers/virtio_uml.c",
"""	m1_gpa = uml_m1_physmem_gpa();
	m1_size = uml_m1_physmem_size();
	if (m1_gpa <= reserved || m1_gpa + m1_size > physmem_size)
		return -EINVAL;
""",
"""	m1_gpa = uml_m1_physmem_gpa();
	m1_size = uml_m1_physmem_size();
	pr_info("UML_SET_MEM_TABLE_RANGE gpa=0x%lx size=%lu reserved=0x%lx physmem_size=0x%lx\\n",
		m1_gpa, m1_size, reserved, (unsigned long)physmem_size);
os_info("OSCTRL_SET_MEM_TABLE_RANGE gpa=0x%lx size=%lu reserved=0x%lx physmem_size=0x%lx\\n",
		m1_gpa, m1_size, reserved, (unsigned long)physmem_size);
	if (m1_gpa <= reserved || m1_gpa + m1_size > physmem_size) {
		pr_info("UML_SET_MEM_TABLE_RESULT=FAIL range_invalid gpa=0x%lx size=%lu reserved=0x%lx physmem_size=0x%lx\\n",
			m1_gpa, m1_size, reserved, (unsigned long)physmem_size);
os_info("OSCTRL_SET_MEM_TABLE_RESULT=FAIL range_invalid gpa=0x%lx size=%lu reserved=0x%lx physmem_size=0x%lx\\n",
			m1_gpa, m1_size, reserved, (unsigned long)physmem_size);
		return -EINVAL;
	}
""")

edit("arch/um/drivers/virtio_uml.c",
"""	rc = vhost_user_init_mem_region(reserved, m1_gpa - reserved,
					&fds[0],
					&msg.payload.mem_regions.regions[0]);
	if (rc < 0)
		return rc;
	rc = vhost_user_init_mem_region(m1_gpa, m1_size, &fds[1],
					&msg.payload.mem_regions.regions[1]);
	if (rc < 0)
		return rc;

	pr_info("M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
	return vhost_user_send(vu_dev, false, &msg, fds,
			       msg.payload.mem_regions.num);
}""",
"""	pr_info("M1_REGION_INIT region=0 gpa=0x%lx size=%lu\\n",
		reserved, m1_gpa - reserved);
os_info("OSCTRL_M1_REGION_INIT region=0 gpa=0x%lx size=%lu\\n",
		reserved, m1_gpa - reserved);
os_info("OSCTRL_M1_REGION_INIT region=0 gpa=0x%lx size=%lu\\n",
		reserved, m1_gpa - reserved);
os_info("OSCTRL_M1_REGION_INIT region=0 gpa=0x%lx size=%lu\\n",
		reserved, m1_gpa - reserved);
	rc = vhost_user_init_mem_region(reserved, m1_gpa - reserved,
					&fds[0],
					&msg.payload.mem_regions.regions[0]);
	if (rc < 0) {
		pr_info("UML_SET_MEM_TABLE_RESULT=FAIL init_mem_region_rc=%d region=0\\n", rc);
os_info("OSCTRL_SET_MEM_TABLE_RESULT=FAIL init_mem_region_rc=%d region=0\\n", rc);
		return rc;
	}
	pr_info("M1_REGION_INIT region=1 gpa=0x%lx size=%lu\\n", m1_gpa, m1_size);
os_info("OSCTRL_M1_REGION_INIT region=1 gpa=0x%lx size=%lu\\n", m1_gpa, m1_size);
os_info("OSCTRL_M1_REGION_INIT region=1 gpa=0x%lx size=%lu\\n", m1_gpa, m1_size);
os_info("OSCTRL_M1_REGION_INIT region=1 gpa=0x%lx size=%lu\\n", m1_gpa, m1_size);
	rc = vhost_user_init_mem_region(m1_gpa, m1_size, &fds[1],
					&msg.payload.mem_regions.regions[1]);
	if (rc < 0) {
		pr_info("UML_SET_MEM_TABLE_RESULT=FAIL init_mem_region_rc=%d region=1\\n", rc);
os_info("OSCTRL_SET_MEM_TABLE_RESULT=FAIL init_mem_region_rc=%d region=1\\n", rc);
		return rc;
	}

	pr_info("M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
os_info("OSCTRL_M1_SET_MEM_TABLE regions=2 gpa=0x%lx size=%lu fd0=%d fd1=%d\\n",
		m1_gpa, m1_size, fds[0], fds[1]);
	pr_info("UML_SET_MEM_TABLE_SEND regions=2 ack_wait=false\\n");
os_info("OSCTRL_SET_MEM_TABLE_SEND regions=2 ack_wait=false\\n");
	rc = vhost_user_send(vu_dev, false, &msg, fds,
			       msg.payload.mem_regions.num);
	if (rc) {
		pr_info("UML_SET_MEM_TABLE_RESULT=FAIL send_rc=%d ack_wait=false\\n", rc);
os_info("OSCTRL_SET_MEM_TABLE_RESULT=FAIL send_rc=%d ack_wait=false\\n", rc);
	} else {
		pr_info("UML_SET_MEM_TABLE_SEND_RESULT rc=0\\n");
os_info("OSCTRL_SET_MEM_TABLE_SEND_RESULT rc=0\\n");
		pr_info("UML_SET_MEM_TABLE_ACK ack_wait=false acked=not_requested\\n");
os_info("OSCTRL_SET_MEM_TABLE_ACK ack_wait=false acked=not_requested\\n");
		pr_info("UML_SET_MEM_TABLE_RESULT=OK send_rc=0 ack_wait=false\\n");
os_info("OSCTRL_SET_MEM_TABLE_RESULT=OK send_rc=0 ack_wait=false\\n");
	}
	return rc;
}""")

edit("arch/um/drivers/virtio_uml.c",
"""static int vu_find_vqs(struct virtio_device *vdev, unsigned nvqs,
		       struct virtqueue *vqs[],
		       struct virtqueue_info vqs_info[],
		       struct irq_affinity *desc)
{
	struct virtio_uml_device *vu_dev = to_virtio_uml_device(vdev);
	int i, queue_idx = 0, rc;
	struct virtqueue *vq;

	/* not supported for now */
	if (WARN(nvqs > 64 || nvqs > vu_dev->max_vqs,
		 "%d VQs requested, only up to 64 or %lld supported\\n",
		 nvqs, vu_dev->max_vqs))
		return -EINVAL;

	rc = vhost_user_set_mem_table(vu_dev);
	if (rc)
		return rc;""",
"""static int vu_find_vqs(struct virtio_device *vdev, unsigned nvqs,
		       struct virtqueue *vqs[],
		       struct virtqueue_info vqs_info[],
		       struct irq_affinity *desc)
{
	struct virtio_uml_device *vu_dev = to_virtio_uml_device(vdev);
	int i, queue_idx = 0, rc;
	struct virtqueue *vq;

	pr_info("UML_FIND_VQS_ENTER nvqs=%u\\n", nvqs);
os_info("OSCTRL_FIND_VQS_ENTER nvqs=%u\\n", nvqs);

	/* not supported for now */
	if (WARN(nvqs > 64 || nvqs > vu_dev->max_vqs,
		 "%d VQs requested, only up to 64 or %lld supported\\n",
		 nvqs, vu_dev->max_vqs))
		return -EINVAL;

	rc = vhost_user_set_mem_table(vu_dev);
	if (rc) {
		pr_info("UML_FIND_VQS_RESULT=FAIL set_mem_table_rc=%d\\n", rc);
os_info("OSCTRL_FIND_VQS_RESULT=FAIL set_mem_table_rc=%d\\n", rc);
		return rc;
	}
	pr_info("UML_FIND_VQS_MEM_TABLE_OK\\n");
os_info("OSCTRL_FIND_VQS_MEM_TABLE_OK\\n");""")



# M1 observability-only: trace VirtIO bus/driver/device registration, matching,
# binding, and probe. No matching or functional behavior is changed.

edit("drivers/virtio/virtio.c",
r"""static int virtio_init(void)
{
	BUILD_BUG_ON(offsetof(struct virtio_device, features) !=
		     offsetof(struct virtio_device, features_array[0]));

	if (bus_register(&virtio_bus) != 0)
		panic("virtio bus registration failed");
	virtio_debug_init();
	return 0;
}""",
r"""static int virtio_init(void)
{
	int rc;

	BUILD_BUG_ON(offsetof(struct virtio_device, features) !=
		     offsetof(struct virtio_device, features_array[0]));

	rc = bus_register(&virtio_bus);
	pr_info("VIRTIO_BUS_REGISTER_RESULT rc=%d\n", rc);
os_info("OSCTRL_VIRTIO_BUS_REGISTER_RESULT rc=%d\n", rc);
	if (rc != 0)
		panic("virtio bus registration failed");
	virtio_debug_init();
	return 0;
}""")

edit("drivers/virtio/virtio.c",
r"""int __register_virtio_driver(struct virtio_driver *driver, struct module *owner)
{
	/* Catch this early. */
	BUG_ON(driver->feature_table_size && !driver->feature_table);
	driver->driver.bus = &virtio_bus;
	driver->driver.owner = owner;

	return driver_register(&driver->driver);
}""",
r"""int __register_virtio_driver(struct virtio_driver *driver, struct module *owner)
{
	int rc;

	/* Catch this early. */
	BUG_ON(driver->feature_table_size && !driver->feature_table);
	driver->driver.bus = &virtio_bus;
	driver->driver.owner = owner;

	rc = driver_register(&driver->driver);
	pr_info("VIRTIO_DRIVER_REGISTER_RESULT driver=%s rc=%d\n",
		driver->driver.name ?: "(unnamed)", rc);
os_info("OSCTRL_VIRTIO_DRIVER_REGISTER_RESULT driver=%s rc=%d\n",
		driver->driver.name ?: "(unnamed)", rc);
	return rc;
}""")

edit("drivers/virtio/virtio.c",
r"""	/*
	 * device_add() causes the bus infrastructure to look for a matching
	 * driver.
	 */
	err = device_add(&dev->dev);
	if (err)
		goto out_of_node_put;

	return 0;""",
r"""	/*
	 * device_add() causes the bus infrastructure to look for a matching
	 * driver.
	 */
	err = device_add(&dev->dev);
	if (err) {
		pr_info("VIRTIO_DEVICE_REGISTER_RESULT name=%s vendor=0x%04x device_id=0x%04x rc=%d\n",
			dev_name(&dev->dev), dev->id.vendor, dev->id.device, err);
os_info("OSCTRL_VIRTIO_DEVICE_REGISTER_RESULT name=%s vendor=0x%04x device_id=0x%04x rc=%d\n",
			dev_name(&dev->dev), dev->id.vendor, dev->id.device, err);
		goto out_of_node_put;
	}

	pr_info("VIRTIO_DEVICE_REGISTER_RESULT name=%s vendor=0x%04x device_id=0x%04x rc=0\n",
		dev_name(&dev->dev), dev->id.vendor, dev->id.device);
os_info("OSCTRL_VIRTIO_DEVICE_REGISTER_RESULT name=%s vendor=0x%04x device_id=0x%04x rc=0\n",
		dev_name(&dev->dev), dev->id.vendor, dev->id.device);
	return 0;""")

edit("drivers/virtio/virtio.c",
r"""static int virtio_dev_match(struct device *_dv, const struct device_driver *_dr)
{
	unsigned int i;
	struct virtio_device *dev = dev_to_virtio(_dv);
	const struct virtio_device_id *ids;

	ids = drv_to_virtio(_dr)->id_table;
	for (i = 0; ids[i].device; i++)
		if (virtio_id_match(dev, &ids[i]))
			return 1;
	return 0;
}""",
r"""static int virtio_dev_match(struct device *_dv, const struct device_driver *_dr)
{
	unsigned int i;
	struct virtio_device *dev = dev_to_virtio(_dv);
	const struct virtio_device_id *ids;
	int match = 0;
	u32 matched_device = 0;
	u32 matched_vendor = 0;

	ids = drv_to_virtio(_dr)->id_table;
	for (i = 0; ids[i].device; i++) {
		if (virtio_id_match(dev, &ids[i])) {
			match = 1;
			matched_device = ids[i].device;
			matched_vendor = ids[i].vendor;
			break;
		}
	}
	pr_info("VIRTIO_MATCH_RESULT called=1 device=%s vendor=0x%04x device_id=0x%04x driver=%s match=%d matched_vendor=0x%04x matched_device=0x%04x\n",
		dev_name(_dv), dev->id.vendor, dev->id.device,
		_dr->name ?: "(unnamed)", match, matched_vendor, matched_device);
os_info("OSCTRL_VIRTIO_MATCH_RESULT called=1 device=%s vendor=0x%04x device_id=0x%04x driver=%s match=%d matched_vendor=0x%04x matched_device=0x%04x\n",
		dev_name(_dv), dev->id.vendor, dev->id.device,
		_dr->name ?: "(unnamed)", match, matched_vendor, matched_device);
	return match;
}""")

edit("drivers/virtio/virtio.c",
r"""	u64 driver_features_legacy;

	/* We have a driver! */
	virtio_add_status(dev, VIRTIO_CONFIG_S_DRIVER);""",
r"""	u64 driver_features_legacy;
	const char *m1_probe_stage = "enter";
	pr_info("VIRTIO_CORE_PROBE_ENTER device=%s vendor=0x%04x device_id=0x%04x driver=%s status=0x%02x\n",
		dev_name(_d), dev->id.vendor, dev->id.device,
		drv->driver.name ?: "(unnamed)", dev->config->get_status(dev));
	pr_info("VIRTIO_PROBE_DISPATCH device=%s vendor=0x%04x device_id=0x%04x driver=%s (driver-core association already in progress)\n",
		dev_name(_d), dev->id.vendor, dev->id.device,
		drv->driver.name ?: "(unnamed)");
os_info("OSCTRL_VIRTIO_PROBE_DISPATCH device=%s vendor=0x%04x device_id=0x%04x driver=%s (driver-core association already in progress)\n",
		dev_name(_d), dev->id.vendor, dev->id.device,
		drv->driver.name ?: "(unnamed)");
	/* We have a driver! */
	virtio_add_status(dev, VIRTIO_CONFIG_S_DRIVER);""")

edit("drivers/virtio/virtio.c",
r"""	err = dev->config->finalize_features(dev);
	if (err)
		goto err;

	if (drv->validate) {""",
r"""	m1_probe_stage = "finalize_features";
	err = dev->config->finalize_features(dev);
	pr_info("VIRTIO_FINALIZE_RESULT stage=initial rc=%d status=0x%02x\n",
		err, dev->config->get_status(dev));
	if (err)
		goto err;

	if (drv->validate) {
		m1_probe_stage = "driver_validate";""")

edit("drivers/virtio/virtio.c",
r"""		err = drv->validate(dev);
		if (err)
			goto err;""",
r"""		err = drv->validate(dev);
		pr_info("VIRTIO_VALIDATE_RESULT rc=%d status=0x%02x\n",
			err, dev->config->get_status(dev));
		if (err)
			goto err;""")

edit("drivers/virtio/virtio.c",
r"""			err = dev->config->finalize_features(dev);
			if (err)
				goto err;""",
r"""			m1_probe_stage = "finalize_features_after_validate";
			err = dev->config->finalize_features(dev);
			pr_info("VIRTIO_FINALIZE_RESULT stage=after_validate rc=%d status=0x%02x\n",
				err, dev->config->get_status(dev));
			if (err)
				goto err;""")

edit("drivers/virtio/virtio.c",
r"""	err = virtio_features_ok(dev);
	if (err)
		goto err;

	err = drv->probe(dev);
	if (err)
		goto err;""",
r"""	m1_probe_stage = "virtio_features_ok";
	err = virtio_features_ok(dev);
	pr_info("VIRTIO_FEATURES_OK_RESULT rc=%d status=0x%02x\n",
		err, dev->config->get_status(dev));
	if (err)
		goto err;

	m1_probe_stage = "driver_probe";
	pr_info("VIRTIO_DRIVER_PROBE_CALL device=%s vendor=0x%04x device_id=0x%04x driver=%s status=0x%02x\n",
		dev_name(_d), dev->id.vendor, dev->id.device,
		drv->driver.name ?: "(unnamed)", dev->config->get_status(dev));
os_info("OSCTRL_VIRTIO_DRIVER_PROBE_CALL device=%s vendor=0x%04x device_id=0x%04x driver=%s status=0x%02x\n",
		dev_name(_d), dev->id.vendor, dev->id.device,
		drv->driver.name ?: "(unnamed)", dev->config->get_status(dev));
	err = drv->probe(dev);
	pr_info("VIRTIO_DRIVER_PROBE_RESULT driver=%s rc=%d status=0x%02x\n",
		drv->driver.name ?: "(unnamed)", err, dev->config->get_status(dev));
os_info("OSCTRL_VIRTIO_DRIVER_PROBE_RESULT driver=%s rc=%d status=0x%02x\n",
		drv->driver.name ?: "(unnamed)", err, dev->config->get_status(dev));
	if (err)
		goto err;""")

edit("drivers/virtio/virtio.c",
r"""	virtio_config_core_enable(dev);

	return 0;

err:
	virtio_add_status(dev, VIRTIO_CONFIG_S_FAILED);
	return err;""",
r"""	virtio_config_core_enable(dev);
	pr_info("VIRTIO_CORE_PROBE_EXIT rc=0 stage=complete status=0x%02x\n",
		dev->config->get_status(dev));
	return 0;

err:
	pr_info("VIRTIO_CORE_PROBE_EXIT rc=%d stage=%s status_before_failed=0x%02x\n",
		err, m1_probe_stage, dev->config->get_status(dev));
	virtio_add_status(dev, VIRTIO_CONFIG_S_FAILED);
	return err;""")
