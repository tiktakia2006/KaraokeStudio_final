import { monitorEventLoopDelay } from 'node:perf_hooks';

const NANOSECONDS_IN_MILLISECOND = 1e6;

export class RuntimeStats {
  constructor({ monitorLoop = true } = {}) {
    this.inflight = 0;
    this.peakInflight = 0;
    this.shed = 0;
    this.draining = false;
    this.loop = monitorLoop ? monitorEventLoopDelay({ resolution: 20 }) : null;
    this.loop?.enable();
  }

  requestStarted() {
    this.inflight += 1;
    if (this.inflight > this.peakInflight) this.peakInflight = this.inflight;
  }

  requestFinished() {
    this.inflight -= 1;
  }

  requestShed() {
    this.shed += 1;
  }

  loopDelay() {
    if (!this.loop || this.loop.count === 0) return { p99: 0, max: 0 };
    return {
      p99: Math.round((this.loop.percentile(99) / NANOSECONDS_IN_MILLISECOND) * 100) / 100,
      max: Math.round((this.loop.max / NANOSECONDS_IN_MILLISECOND) * 100) / 100,
    };
  }

  snapshot() {
    const memory = process.memoryUsage();
    const delay = this.loopDelay();
    return {
      inflight: this.inflight,
      peakInflight: this.peakInflight,
      shedRequests: this.shed,
      draining: this.draining,
      rssBytes: memory.rss,
      heapUsedBytes: memory.heapUsed,
      eventLoopP99Ms: delay.p99,
      eventLoopMaxMs: delay.max,
    };
  }

  gauges() {
    const snapshot = this.snapshot();
    this.loop?.reset();
    return {
      inflight_requests: snapshot.inflight,
      inflight_requests_peak: snapshot.peakInflight,
      draining: snapshot.draining ? 1 : 0,
      process_resident_bytes: snapshot.rssBytes,
      process_heap_used_bytes: snapshot.heapUsedBytes,
      event_loop_delay_p99_ms: snapshot.eventLoopP99Ms,
      event_loop_delay_max_ms: snapshot.eventLoopMaxMs,
    };
  }

  stop() {
    this.loop?.disable();
  }
}
