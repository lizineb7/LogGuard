// Wording of the four detection rules (design hand-off: rule cards and alert detail).
import type { Rule, RuleType } from './types'

interface RuleInfo {
  description: string
  key: 'ip' | 'service'
  thresholdLabel: string
  explain: (r: Pick<Rule, 'threshold' | 'windowSeconds'>) => string
}

export const RULE_INFO: Record<RuleType, RuleInfo> = {
  BRUTE_FORCE: {
    description: 'Failed logins from a single source IP.',
    key: 'ip',
    thresholdLabel: 'Threshold',
    explain: (r) => `${r.threshold} or more LOGIN_FAILED events from one source IP within ${r.windowSeconds} s.`,
  },
  ERROR_BURST: {
    description: 'ERROR-level events or 5xx responses per service.',
    key: 'service',
    thresholdLabel: 'Threshold',
    explain: (r) => `${r.threshold} or more ERROR-level events or 5xx responses from one service within ${r.windowSeconds} s.`,
  },
  LATENCY_SPIKE: {
    description: 'Average latencyMs per service, minimum 10 samples.',
    key: 'service',
    thresholdLabel: 'Avg (ms)',
    explain: (r) => `Average latencyMs of ${r.threshold} ms or more over ${r.windowSeconds} s (min. 10 samples).`,
  },
  SUSPICIOUS_LOGIN: {
    description: 'A successful login from an IP with recent failures.',
    key: 'ip',
    thresholdLabel: 'Failures',
    explain: (r) =>
      `LOGIN_SUCCESS from an IP that had ${r.threshold}+ LOGIN_FAILED in the previous ${r.windowSeconds} s. Possible account compromise.`,
  },
}

export function ruleInfo(type: RuleType): RuleInfo {
  return RULE_INFO[type] ?? {
    description: '',
    key: 'ip',
    thresholdLabel: 'Threshold',
    explain: (r) => `Threshold ${r.threshold} within ${r.windowSeconds} s.`,
  }
}
