import type { RuleType, Severity } from './types'

/** Scenarios of POST /api/system/simulate-attack?scenario=... (DevTools.Scenario on the server). */
export type ScenarioName = 'BRUTE_FORCE' | 'CREDENTIAL_STUFFING' | 'ACCOUNT_COMPROMISE' | 'ERROR_BURST' | 'LATENCY_SPIKE'

export interface ScenarioInfo {
  name: ScenarioName
  label: string
  description: string
  /** The rule this attack should raise, and its default severity (the live one comes from /api/rules). */
  rule: RuleType
  severity: Severity
}

/** The entries of the "Simulate attack" menu, in display order. */
export const SCENARIOS: ScenarioInfo[] = [
  { name: 'BRUTE_FORCE', label: 'Brute force', description: '12 wrong passwords for root from one IP', rule: 'BRUTE_FORCE', severity: 'HIGH' },
  { name: 'CREDENTIAL_STUFFING', label: 'Credential stuffing', description: '12 different user names from one IP', rule: 'BRUTE_FORCE', severity: 'HIGH' },
  { name: 'ACCOUNT_COMPROMISE', label: 'Account compromise', description: '4 wrong passwords, then the right one', rule: 'SUSPICIOUS_LOGIN', severity: 'CRITICAL' },
  { name: 'ERROR_BURST', label: 'Error burst', description: 'api-service fails 70% of requests for 30 s', rule: 'ERROR_BURST', severity: 'MEDIUM' },
  { name: 'LATENCY_SPIKE', label: 'Latency spike', description: 'api-service answers 1.5 s slower for 90 s', rule: 'LATENCY_SPIKE', severity: 'MEDIUM' },
]

/** Answer of the simulation (DevTools.Simulation). */
export interface SimulationResult {
  scenario: ScenarioName
  rule: RuleType
  ip: string | null
  requests: number
  summary: string
  /**
   * Set when no NEW alert will appear: an OPEN alert for the same rule and key absorbs the attack
   * (de-duplication), or the rule's cooldown is running. ERROR_BURST / LATENCY_SPIKE use one key per service.
   */
  alertNote?: string | null
  existingAlertId?: number | null
}
