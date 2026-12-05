import { DiagnosticClassification, EvidenceSource } from "../types";

interface FilterBarProps {
  selectedClassification: string;
  onClassificationChange: (value: string) => void;
  selectedEvidenceSource: EvidenceSource | "all";
  onEvidenceSourceChange: (value: EvidenceSource | "all") => void;
  periodDays?: 7 | 30 | 90;
  onPeriodDaysChange?: (value: 7 | 30 | 90) => void;
  networkType?: string;
  onNetworkTypeChange?: (value: string) => void;
}

const CLASSIFICATIONS: Array<{ value: string; label: string }> = [
  { value: "all", label: "All Classifications" },
  { value: "healthy_coverage", label: "Healthy Coverage" },
  { value: "coverage_dead_zone", label: "Coverage Dead Zone" },
  { value: "congestion_like_degradation", label: "Congestion-Like Degradation" },
  { value: "handover_instability", label: "Handover Instability" },
  { value: "service_outage", label: "Service Outage" },
  { value: "interference_suspected", label: "Interference Suspected" },
];

export function FilterBar({
  selectedClassification,
  onClassificationChange,
  selectedEvidenceSource,
  onEvidenceSourceChange,
  periodDays = 30,
  onPeriodDaysChange,
  networkType = "all",
  onNetworkTypeChange,
}: FilterBarProps) {
  return (
    <div className="filter-bar">
      <label>
        <span>Root Cause</span>
        <select
          value={selectedClassification}
          onChange={(e) => onClassificationChange(e.target.value as DiagnosticClassification | "all")}
        >
          {CLASSIFICATIONS.map((c) => (
            <option key={c.value} value={c.value}>
              {c.label}
            </option>
          ))}
        </select>
      </label>

      <label>
        <span>Evidence Source</span>
        <select
          value={selectedEvidenceSource}
          onChange={(e) => onEvidenceSourceChange(e.target.value as EvidenceSource | "all")}
        >
          <option value="all">Observed + Inferred</option>
          <option value="observed_aggregate">Observed Aggregate Only</option>
          <option value="inferred_estimate">Inferred Estimate Only</option>
        </select>
      </label>

      {onPeriodDaysChange && (
        <label>
          <span>Period</span>
          <select
            aria-label="Period"
            value={String(periodDays)}
            onChange={(e) => onPeriodDaysChange(Number(e.target.value) as 7 | 30 | 90)}
          >
            <option value="7">Last 7 days</option>
            <option value="30">Last 30 days</option>
            <option value="90">Last 90 days</option>
          </select>
        </label>
      )}

      {onNetworkTypeChange && (
        <label>
          <span>Network</span>
          <select
            aria-label="Network"
            value={networkType}
            onChange={(e) => onNetworkTypeChange(e.target.value)}
          >
            <option value="all">All Networks</option>
            <option value="4g">4G</option>
            <option value="5g">5G</option>
            <option value="wifi">Wi-Fi</option>
            <option value="3g">3G</option>
            <option value="2g">2G</option>
          </select>
        </label>
      )}
    </div>
  );
}
