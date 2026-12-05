import React from "react";

function ChatIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path
        d="M4 5.5h16a1 1 0 0 1 1 1V15a1 1 0 0 1-1 1H9l-4 3.5V16H4a1 1 0 0 1-1-1V6.5a1 1 0 0 1 1-1Z"
        strokeLinejoin="round"
      />
    </svg>
  );
}

function UploadIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path d="M12 15V4m0 0 3.5 3.5M12 4 8.5 7.5" strokeLinecap="round" strokeLinejoin="round" />
      <path d="M4 15v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function ChartIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path d="M4 20V10M10 20V4M16 20v-7M22 20H2" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function JiraIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path
        d="M12 3 4 9.5 12 16l8-6.5L12 3Z"
        strokeLinejoin="round"
      />
      <path d="M12 16v5" strokeLinecap="round" />
      <path d="M8 18.5 12 21l4-2.5" strokeLinejoin="round" />
    </svg>
  );
}

function PlugIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path d="M9 3v4M15 3v4" strokeLinecap="round" />
      <path
        d="M7 7h10v4a5 5 0 0 1-10 0V7Z"
        strokeLinejoin="round"
      />
      <path d="M12 16v5" strokeLinecap="round" />
    </svg>
  );
}

function MeetingIcon() {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6">
      <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 18c-4.41 0-8-3.59-8-8s3.59-8 8-8 8 3.59 8 8-3.59 8-8 8zm3.5-9c.83 0 1.5-.67 1.5-1.5S16.33 8 15.5 8 14 8.67 14 9.5s.67 1.5 1.5 1.5zm-7 0c.83 0 1.5-.67 1.5-1.5S9.33 8 8.5 8 7 8.67 7 9.5 7.67 11 8.5 11zm3.5 6.5c2.33 0 4.31-1.46 5.11-3.5H6.89c.8 2.04 2.78 3.5 5.11 3.5z" fill="currentColor" />
    </svg>
  );
}

const menuItems = [
  {
    id: "chat",
    label: "Q&A Workspace",
    Icon: ChatIcon
  },
  {
    id: "admin",
    label: "Knowledge Ingestion",
    Icon: UploadIcon
  },
  {
    id: "meeting",
    label: "Meeting Intelligence",
    Icon: MeetingIcon
  },
  {
    id: "jira",
    label: "Jira Issues",
    Icon: JiraIcon
  },
  {
    id: "cost",
    label: "Cost Dashboard",
    Icon: ChartIcon
  },
  {
    id: "integrations",
    label: "Integrations",
    Icon: PlugIcon
  }
];

function Sidebar({
  activePage,
  onPageChange,
  collapsed,
  onToggle
}) {
  return (
    <aside
      className={`kb-sidebar ${
        collapsed ? "kb-sidebar--collapsed" : ""
      }`}
    >
      <div className="kb-sidebar__header">
        <div className="kb-sidebar__logo">KB</div>

        {!collapsed && (
          <div className="kb-sidebar__brand">
            <strong>KnowledgeBridge</strong>
            <span>AI Knowledge Platform</span>
          </div>
        )}

        <button
          type="button"
          className="kb-sidebar__toggle"
          onClick={onToggle}
          aria-label={collapsed ? "Expand menu" : "Collapse menu"}
          title={collapsed ? "Expand menu" : "Collapse menu"}
        >
          {collapsed ? "›" : "‹"}
        </button>
      </div>

      <nav className="kb-sidebar__navigation">
        {menuItems.map((item) => (
          <button
            type="button"
            key={item.id}
            className={`kb-sidebar__item ${
              activePage === item.id
                ? "kb-sidebar__item--active"
                : ""
            }`}
            onClick={() => onPageChange(item.id)}
            title={collapsed ? item.label : undefined}
          >
            <span className="kb-sidebar__icon">
              <item.Icon />
            </span>

            {!collapsed && (
              <span className="kb-sidebar__label">
                {item.label}
              </span>
            )}
          </button>
        ))}
      </nav>

      {!collapsed && (
        <div className="kb-sidebar__footer">
          <span className="kb-status-dot" aria-hidden="true" />
          Workspace connected
        </div>
      )}
    </aside>
  );
}

export default Sidebar;