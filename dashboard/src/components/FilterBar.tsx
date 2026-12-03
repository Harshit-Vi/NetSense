import { DiagnosticClassification, EvidenceSource } from "../types";

interface FilterBarProps {
  selectedClassification: string;
  onClassificationChange: (value: string) => void;
  selectedEvidenceSource: EvidenceSource | "all";
  onEvidenceSourceChange: (value: EvidenceSource | "all") => void;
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
    </div>
  );
}
