import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  analyzeMeeting,
  ingestFile,
  ingestMedia,
  listPages,
} from "../api/knowledgeBridgeApi";

const DOCUMENT_EXTENSIONS = [".txt", ".md"];
const MEDIA_EXTENSIONS = [".mp3", ".wav", ".m4a", ".mp4", ".mov", ".webm"];
const DOCUMENT_MAX_BYTES = 5 * 1024 * 1024;
const MEDIA_MAX_BYTES = 50 * 1024 * 1024;

function Spinner() {
  return <span className="spinner" aria-label="Loading" />;
}

function EmptyState({ icon, title, description }) {
  return (
    <div className="empty-state">
      <div className="empty-icon">{icon}</div>
      <h3>{title}</h3>
      <p>{description}</p>
    </div>
  );
}

function isMediaFile(file) {
  const normalizedName = file.name.toLowerCase();
  return MEDIA_EXTENSIONS.some((extension) => normalizedName.endsWith(extension));
}

function hasSupportedExtension(fileName, extensions) {
  const normalizedName = fileName.toLowerCase();
  return extensions.some((extension) => normalizedName.endsWith(extension));
}

function formatUpdatedAt(value) {
  if (!value) return "Unknown";

  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function MeetingSelectionMode({ selectedMode, onModeChange }) {
  return (
    <div className="mode-switch" role="tablist" aria-label="Meeting selection method">
      <button
        type="button"
        className={selectedMode === "existing" ? "active" : ""}
        onClick={() => onModeChange("existing")}
        role="tab"
        aria-selected={selectedMode === "existing"}
      >
        Select Existing
      </button>

      <button
        type="button"
        className={selectedMode === "upload" ? "active" : ""}
        onClick={() => onModeChange("upload")}
        role="tab"
        aria-selected={selectedMode === "upload"}
      >
        Upload New
      </button>
    </div>
  );
}

function MeetingSlugInput({ value, onChange, pages, loading }) {
  const [showSuggestions, setShowSuggestions] = useState(false);
  const inputRef = useRef(null);
  const suggestionsRef = useRef(null);

  const filteredPages = useMemo(() => {
    if (!value) return pages;

    const lowerValue = value.toLowerCase();
    return pages.filter(
      (page) =>
        (page.slug && page.slug.toLowerCase().includes(lowerValue)) ||
        (page.title && page.title.toLowerCase().includes(lowerValue))
    );
  }, [value, pages]);

  function handleSelectPage(page) {
    onChange(page.slug);
    setShowSuggestions(false);
  }

  function handleClickOutside(event) {
    // Don't close if clicking inside the input or suggestions container
    if (
      inputRef.current &&
      inputRef.current.contains(event.target)
    ) {
      return;
    }

    if (
      suggestionsRef.current &&
      suggestionsRef.current.contains(event.target)
    ) {
      return;
    }

    setShowSuggestions(false);
  }

  useEffect(() => {
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  return (
    <div className="meeting-slug-input-wrapper">
      <input
        ref={inputRef}
        type="text"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        onFocus={() => setShowSuggestions(true)}
        placeholder="Type to search or enter slug manually"
        aria-label="Meeting slug or transcript title"
        aria-autocomplete="list"
        disabled={loading}
      />

      {showSuggestions && filteredPages.length > 0 && (
        <div 
          ref={suggestionsRef}
          className="meeting-slug-suggestions" 
          role="listbox" 
          aria-label="Meeting transcript suggestions"
        >
          {filteredPages.map((page) => (
            <button
              key={page.slug}
              type="button"
              className="meeting-slug-option"
              onClick={() => handleSelectPage(page)}
              role="option"
              aria-selected="false"
            >
              <div className="suggestion-title">{page.title || page.slug}</div>
              <div className="suggestion-meta">
                <span className="suggestion-slug">{page.slug}</span>
                <span className="suggestion-date">{formatUpdatedAt(page.updatedAt)}</span>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

function FileUploadZone({
  file,
  isDragging,
  onDragEnter,
  onDragOver,
  onDragLeave,
  onDrop,
  onFileSelect,
  disabled,
  uploadProgress,
  loading,
}) {
  const fileInputRef = useRef(null);

  return (
    <div>
      <label
        className={`upload-zone ${file ? "has-file" : ""} ${isDragging ? "is-dragging" : ""}`}
        onDragEnter={onDragEnter}
        onDragOver={onDragOver}
        onDragLeave={onDragLeave}
        onDrop={onDrop}
      >
        <input
          ref={fileInputRef}
          className="file-input"
          type="file"
          accept=".txt,.md,.mp3,.wav,.m4a,.mp4,.mov,.webm,text/plain,text/markdown,audio/*,video/*"
          onChange={(event) => onFileSelect(event.target.files?.[0])}
          disabled={disabled}
        />

        <span className="upload-icon" aria-hidden="true">
          ⇧
        </span>

        <strong>
          {isDragging
            ? "Drop the file here"
            : file
              ? file.name
              : "Choose a document, audio, or video file"}
        </strong>

        <span>
          {file
            ? `${(file.size / 1024 / 1024).toFixed(2)} MB selected`
            : "TXT/Markdown up to 5 MB · Audio/video up to 50 MB"}
        </span>

        {!file && !isDragging && (
          <span className="upload-browse-hint">
            Click anywhere in this area to browse
          </span>
        )}
      </label>

      {loading && uploadProgress !== null && (
        <div
          className="upload-progress"
          role="progressbar"
          aria-valuenow={Math.round(uploadProgress)}
          aria-valuemin={0}
          aria-valuemax={100}
        >
          <div className="upload-progress-track">
            <div
              className="upload-progress-bar"
              style={{
                width: `${uploadProgress}%`,
              }}
            />
          </div>

          <span className="upload-progress-label">
            Uploading… {uploadProgress}%
          </span>
        </div>
      )}
    </div>
  );
}

function MeetingSummaryCard({ summary }) {
  if (!summary) {
    return (
      <div className="result-card">
        <h3>Meeting Summary</h3>
        <p className="empty-result">No summary available.</p>
      </div>
    );
  }

  return (
    <div className="result-card">
      <h3>Meeting Summary</h3>
      <p className="summary-text">{summary}</p>
    </div>
  );
}

function DecisionsSection({ decisions }) {
  if (!decisions || decisions.length === 0) {
    return (
      <div className="result-section">
        <h3>Decisions</h3>
        <p className="empty-result">No confirmed decisions were identified.</p>
      </div>
    );
  }

  return (
    <div className="result-section">
      <h3>Decisions</h3>
      <div className="decisions-list">
        {decisions.map((decision, index) => (
          <div key={index} className="decision-item">
            <div className="decision-description">{decision.description}</div>
            {decision.sourceTimestamp && (
              <div className="decision-timestamp">
                <span className="timestamp-label">Source:</span>
                <span className="timestamp-value">{decision.sourceTimestamp}</span>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

function ActionItemsSection({ actionItems }) {
  if (!actionItems || actionItems.length === 0) {
    return (
      <div className="result-section">
        <h3>Action Items</h3>
        <p className="empty-result">No action items were identified.</p>
      </div>
    );
  }

  return (
    <div className="result-section">
      <h3>Action Items</h3>
      <div className="action-items-table">
        {actionItems.map((item, index) => (
          <div key={index} className="action-item-row">
            <div className="action-description">{item.description}</div>
            <div className="action-meta">
              <span>
                <strong>Owner:</strong> {item.owner || "Not specified"}
              </span>
              <span>
                <strong>Due:</strong> {item.dueDate || "Not specified"}
              </span>
              {item.sourceTimestamp && (
                <span>
                  <strong>Source:</strong> {item.sourceTimestamp}
                </span>
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function TypeBadge({ type }) {
  return (
    <span className={`type-badge type-badge--${(type || "story").toLowerCase()}`}>
      {type || "Story"}
    </span>
  );
}

function ConfidenceBadge({ confidence }) {
  return (
    <span className={`confidence-badge confidence-badge--${(confidence || "medium").toLowerCase()}`}>
      {confidence || "Medium"}
    </span>
  );
}

function RequirementCandidatesSection({ candidates }) {
  if (!candidates || candidates.length === 0) {
    return (
      <div className="result-section">
        <h3>Requirement Candidates</h3>
        <p className="empty-result">No Jira requirements were recommended.</p>
      </div>
    );
  }

  return (
    <div className="result-section">
      <h3>Requirement Candidates</h3>
      <div className="requirement-cards">
        {candidates.map((candidate, index) => (
          <div key={index} className="requirement-card">
            <div className="requirement-header">
              <div className="requirement-badges">
                <TypeBadge type={candidate.suggestedType} />
                <ConfidenceBadge confidence={candidate.confidence} />
              </div>
              {candidate.sourceTimestamp && (
                <span className="requirement-timestamp">{candidate.sourceTimestamp}</span>
              )}
            </div>

            <h4 className="requirement-summary">{candidate.summary}</h4>

            {candidate.description && (
              <div className="requirement-description">{candidate.description}</div>
            )}

            {candidate.priority && (
              <div className="requirement-priority">
                <strong>Priority:</strong> {candidate.priority}
              </div>
            )}

            {candidate.acceptanceCriteria && candidate.acceptanceCriteria.length > 0 && (
              <div className="requirement-criteria">
                <strong>Acceptance Criteria:</strong>
                <ul>
                  {candidate.acceptanceCriteria.map((criterion, idx) => (
                    <li key={idx}>{criterion}</li>
                  ))}
                </ul>
              </div>
            )}

            {candidate.missingInformation && candidate.missingInformation.length > 0 && (
              <div className="requirement-missing">
                <strong>Missing Information:</strong>
                <ul>
                  {candidate.missingInformation.map((info, idx) => (
                    <li key={idx}>{info}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

function ClarifyingQuestionsSection({ questions }) {
  if (!questions || questions.length === 0) {
    return null;
  }

  return (
    <div className="result-section">
      <h3>Questions to resolve before Jira creation</h3>
      <ol className="clarifying-questions-list">
        {questions.map((question, index) => (
          <li key={index}>{question}</li>
        ))}
      </ol>
    </div>
  );
}

function JiraRecommendationSection({ recommendation }) {
  if (!recommendation) {
    return null;
  }

  const { recommended, suggestedAction, reason } = recommendation;

  return (
    <div className="result-section">
      <h3>Jira Recommendation</h3>
      <div className={`recommendation-card recommendation-${recommended ? "recommended" : "not-recommended"}`}>
        <div className="recommendation-status">
          <strong>
            {recommended ? "✓ Ready for Jira creation" : "⚠ Not ready for Jira creation"}
          </strong>
        </div>

        <div className="recommendation-action">
          <strong>Suggested action:</strong> {suggestedAction}
        </div>

        {reason && (
          <div className="recommendation-reason">
            <strong>Reason:</strong> {reason}
          </div>
        )}

        <div className="recommendation-note">
          Jira creation will be available after review and approval.
        </div>
      </div>
    </div>
  );
}

function MeetingIntelligence() {
  const [selectionMode, setSelectionMode] = useState("existing");
  const [pages, setPages] = useState([]);
  const [pagesLoading, setPagesLoading] = useState(false);
  const [pagesError, setPagesError] = useState("");

  const [meetingSlug, setMeetingSlug] = useState("");
  const [projectKey, setProjectKey] = useState("KB");
  const [file, setFile] = useState(null);
  const [isDragging, setIsDragging] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(null);
  const [uploadLoading, setUploadLoading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const [uploadSuccess, setUploadSuccess] = useState(null);

  const [analyzing, setAnalyzing] = useState(false);
  const [analysisError, setAnalysisError] = useState("");
  const [analysisResult, setAnalysisResult] = useState(null);

  const fileInputKeyRef = useRef(0);

  // Load pages on mount
  const loadPages = useCallback(async () => {
    setPagesLoading(true);
    setPagesError("");

    try {
      const result = await listPages();
      setPages(result);
    } catch (requestError) {
      setPagesError(
        requestError.message || "Unable to load previously ingested transcripts."
      );
    } finally {
      setPagesLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPages();
  }, [loadPages]);

  function handleDragEnter(event) {
    event.preventDefault();
    event.stopPropagation();
    setIsDragging(true);
  }

  function handleDragOver(event) {
    event.preventDefault();
    event.stopPropagation();
  }

  function handleDragLeave(event) {
    event.preventDefault();
    event.stopPropagation();
    setIsDragging(false);
  }

  function handleFileDrop(event) {
    event.preventDefault();
    event.stopPropagation();
    setIsDragging(false);

    const droppedFile = event.dataTransfer?.files?.[0];
    if (droppedFile) {
      handleFileSelection(droppedFile);
    }
  }

  function handleFileSelection(selectedFile) {
    setUploadError("");
    setUploadSuccess(null);

    if (!selectedFile) {
      return;
    }

    if (isMediaFile(selectedFile)) {
      if (selectedFile.size > MEDIA_MAX_BYTES) {
        setUploadError(
          `File is too large. Media files must be smaller than ${(MEDIA_MAX_BYTES / 1024 / 1024).toFixed(0)} MB.`
        );
        return;
      }
    } else if (hasSupportedExtension(selectedFile.name, DOCUMENT_EXTENSIONS)) {
      if (selectedFile.size > DOCUMENT_MAX_BYTES) {
        setUploadError(
          `File is too large. Documents must be smaller than ${(DOCUMENT_MAX_BYTES / 1024 / 1024).toFixed(0)} MB.`
        );
        return;
      }
    } else {
      if (selectionMode === "upload") {
        setUploadError("Please select a TXT or Markdown meeting transcript.");
      } else {
        setUploadError(
          "Unsupported file type. Please upload TXT, Markdown, or audio/video files."
        );
      }
      return;
    }

    setFile(selectedFile);
  }

  async function handleUpload() {
    if (!file) {
      setUploadError("Please select a TXT or Markdown meeting transcript.");
      return;
    }

    // Verify the selected file is an actual File object
    if (!(file instanceof File)) {
      setUploadError("Please select a TXT or Markdown meeting transcript.");
      return;
    }

    setUploadError("");
    setUploadSuccess(null);
    setUploadLoading(true);

    try {
      let result;

      if (isMediaFile(file)) {
        result = await ingestMedia(
          {
            title: file.name,
            tags: "meeting,transcript,requirements,jira",
            file,
          },
          (percent) => {
            setUploadProgress(percent);
          }
        );
      } else {
        // Generate title by removing only the final extension
        let documentTitle = file.name;
        if (documentTitle.endsWith('.md')) {
          documentTitle = documentTitle.slice(0, -3);
        } else if (documentTitle.endsWith('.txt')) {
          documentTitle = documentTitle.slice(0, -4);
        }

        // Pass the actual File object to ingestFile()
        result = await ingestFile(
          {
            title: documentTitle,
            file,
          },
          (percent) => {
            setUploadProgress(percent);
          }
        );
      }

      const returnedSlug = result?.slug;

      setUploadSuccess({
        message: result?.message || "File uploaded successfully.",
        slug: returnedSlug,
      });

      if (returnedSlug) {
        setMeetingSlug(returnedSlug);
      }

      setFile(null);
      fileInputKeyRef.current += 1;
    } catch (requestError) {
      let errorMessage = requestError.message || "Upload failed.";

      if (requestError.status === 413 || requestError.message?.includes("413")) {
        errorMessage =
          "This transcript is too large for Phase 1 analysis. Use a shorter transcript or increase the configured meeting-analysis limit.";
      }

      setUploadError(errorMessage);
    } finally {
      setUploadLoading(false);
      setUploadProgress(null);
    }
  }

  function resetUploadForm() {
    setFile(null);
    setUploadError("");
    setUploadSuccess(null);
    setUploadProgress(null);
    fileInputKeyRef.current += 1;
  }

  async function handleAnalyze() {
    if (!meetingSlug.trim()) {
      setAnalysisError("Please select or enter a meeting transcript.");
      return;
    }

    if (!projectKey.trim()) {
      setAnalysisError("Please enter a Jira project key.");
      return;
    }

    setAnalyzing(true);
    setAnalysisError("");
    setAnalysisResult(null);

    try {
      const result = await analyzeMeeting({
        meetingSlug: meetingSlug.trim(),
        projectKey: projectKey.trim(),
      });

      setAnalysisResult(result);
    } catch (requestError) {
      let errorMessage = requestError.message || "Analysis failed.";

      if (requestError.status === 413 || errorMessage.includes("413")) {
        errorMessage =
          "This transcript is too large for Phase 1 analysis. Use a shorter transcript or increase the configured meeting-analysis limit.";
      }

      setAnalysisError(errorMessage);
    } finally {
      setAnalyzing(false);
    }
  }

  return (
    <main className="meeting-intelligence-page">
      <section className="panel meeting-panel">
        <div className="panel-heading">
          <div>
            <span className="eyebrow">Meeting Intelligence</span>
            <h1>Analyze Meeting Transcripts</h1>
            <p>
              Extract decisions, action items, and Jira requirements from meeting
              recordings and transcripts.
            </p>
          </div>
        </div>

        {/* Meeting Selection */}
        <div className="meeting-section">
          <h2>Select a Meeting</h2>

          <MeetingSelectionMode
            selectedMode={selectionMode}
            onModeChange={setSelectionMode}
          />

          {selectionMode === "existing" && (
            <div className="meeting-mode-content">
              <label htmlFor="meeting-slug" className="form-label">
                Select an ingested meeting transcript
              </label>

              {pagesError && (
                <div className="alert error">
                  {pagesError}
                  <button type="button" onClick={loadPages}>
                    Try again
                  </button>
                </div>
              )}

              {pagesLoading ? (
                <div className="loading-placeholder">
                  <Spinner />
                  Loading transcripts…
                </div>
              ) : pages.length === 0 ? (
                <EmptyState
                  icon="📄"
                  title="No transcripts found"
                  description="Upload a transcript first to analyze it."
                />
              ) : (
                <MeetingSlugInput
                  value={meetingSlug}
                  onChange={setMeetingSlug}
                  pages={pages}
                  loading={analyzing}
                />
              )}
            </div>
          )}

          {selectionMode === "upload" && (
            <div className="meeting-mode-content">
              <label className="form-label">Upload a new transcript</label>

              <FileUploadZone
                file={file}
                isDragging={isDragging}
                onDragEnter={handleDragEnter}
                onDragOver={handleDragOver}
                onDragLeave={handleDragLeave}
                onDrop={handleFileDrop}
                onFileSelect={handleFileSelection}
                disabled={uploadLoading}
                uploadProgress={uploadProgress}
                loading={uploadLoading}
              />

              {uploadError && (
                <div className="alert error">{uploadError}</div>
              )}

              {uploadSuccess && (
                <div className="alert success">
                  <strong>✓ Upload successful</strong>
                  <p>{uploadSuccess.message}</p>
                  {uploadSuccess.slug && (
                    <p className="upload-slug">
                      Transcript selected: <code>{uploadSuccess.slug}</code>
                    </p>
                  )}
                </div>
              )}

              {file && (
                <div className="form-actions">
                  <button
                    type="button"
                    className="secondary-button"
                    onClick={resetUploadForm}
                    disabled={uploadLoading}
                  >
                    Clear
                  </button>

                  <button
                    type="button"
                    className="primary-button"
                    onClick={handleUpload}
                    disabled={
                      uploadLoading ||
                      !file ||
                      !(file instanceof File) ||
                      !hasSupportedExtension(file.name, DOCUMENT_EXTENSIONS)
                    }
                  >
                    {uploadLoading ? (
                      <>
                        <Spinner />
                        Uploading…
                      </>
                    ) : (
                      "Upload Transcript"
                    )}
                  </button>
                </div>
              )}
            </div>
          )}
        </div>

        {/* Analysis Form */}
        <div className="meeting-section">
          <h2>Analyze Meeting</h2>

          <div className="analysis-form">
            <div className="form-group">
              <label htmlFor="project-key" className="form-label">
                Jira Project Key
              </label>
              <input
                id="project-key"
                type="text"
                value={projectKey}
                onChange={(event) => setProjectKey(event.target.value)}
                placeholder="e.g., KB"
                disabled={analyzing}
              />
            </div>

            {analysisError && (
              <div className="alert error">{analysisError}</div>
            )}

            <div className="form-actions">
              <button
                type="button"
                className="primary-button"
                onClick={handleAnalyze}
                disabled={analyzing || !meetingSlug.trim()}
              >
                {analyzing ? (
                  <>
                    <Spinner />
                    Analyzing meeting…
                  </>
                ) : (
                  "Analyze Meeting"
                )}
              </button>
            </div>
          </div>
        </div>
      </section>

      {/* Results */}
      {analysisResult && (
        <section className="panel meeting-results-panel">
          <div className="panel-heading">
            <div>
              <h2>Analysis Results</h2>
            </div>
          </div>

          <div className="results-grid">
            <MeetingSummaryCard summary={analysisResult.meetingSummary} />

            <DecisionsSection decisions={analysisResult.decisions} />

            <ActionItemsSection actionItems={analysisResult.actionItems} />

            <RequirementCandidatesSection
              candidates={analysisResult.requirementCandidates}
            />

            <ClarifyingQuestionsSection
              questions={analysisResult.clarifyingQuestions}
            />

            <JiraRecommendationSection
              recommendation={analysisResult.jiraRecommendation}
            />
          </div>
        </section>
      )}
    </main>
  );
}

export default MeetingIntelligence;
