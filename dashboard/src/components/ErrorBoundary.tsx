import { Component, ErrorInfo, ReactNode } from "react";

interface Props {
  children: ReactNode;
  fallbackTitle?: string;
}

interface State {
  hasError: boolean;
  message: string;
}

export class ErrorBoundary extends Component<Props, State> {
  state: State = { hasError: false, message: "" };

  static getDerivedStateFromError(error: Error): State {
    return { hasError: true, message: error.message || "Unexpected rendering error" };
  }

  componentDidCatch(error: Error, info: ErrorInfo): void {
    console.error("Dashboard ErrorBoundary caught:", error.name, info.componentStack ? "stack_present" : "no_stack");
  }

  render() {
    if (this.state.hasError) {
      return (
        <section className="panel" role="alert" aria-live="assertive">
          <h2>{this.props.fallbackTitle ?? "Panel unavailable"}</h2>
          <p className="muted">{this.state.message}</p>
          <button
            type="button"
            onClick={() => this.setState({ hasError: false, message: "" })}
          >
            Retry panel
          </button>
        </section>
      );
    }
    return this.props.children;
  }
}
