import type { ReactNode } from "react";

export default function PageIntro({ eyebrow, title, description, action }: {
  eyebrow: string;
  title: string;
  description?: string;
  action?: ReactNode;
}) {
  return <header className="page-intro">
    <div className="page-intro-copy">
      <div className="page-eyebrow">{eyebrow}</div>
      <h1>{title}</h1>
      {description && <p>{description}</p>}
    </div>
    {action && <div className="page-intro-action">{action}</div>}
  </header>;
}
