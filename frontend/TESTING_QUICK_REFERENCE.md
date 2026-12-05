# Meeting Intelligence Phase 1 - Quick Testing Reference

## Verify Feature is Integrated

1. **Navigation** ✓
   ```
   Sidebar should show: Q&A Workspace | Knowledge Ingestion | Meeting Intelligence | Jira Issues | Cost Dashboard | Integrations
   ```

2. **Click Meeting Intelligence**
   - Should display page with heading "Analyze Meeting Transcripts"
   - Two mode buttons: "Select Existing" and "Upload New"

## Test Existing Transcript Selection

1. **Prerequisites**
   - Backend must have at least one ingested transcript/media file

2. **Steps**
   - Click "Select Existing" tab
   - Search box should appear below "Select an ingested meeting transcript"
   - Type part of a transcript title or slug
   - Suggestions should appear with:
     - Title
     - Slug
     - Last updated date
   - Click a suggestion to select it

3. **Expected Result**
   - Selected slug appears in the meeting slug field
   - Can proceed to analysis

## Test File Upload

1. **Prerequisites**
   - None (creates new transcript)

2. **Steps**
   - Click "Upload New" tab
   - Drag a file onto the upload zone OR click to browse
   - Supported files: .txt, .md, .mp3, .wav, .m4a, .mp4, .mov, .webm
   - Observe upload progress

3. **Expected Results**
   - Upload progress bar shows percentage
   - After upload completes:
     - Green success alert appears
     - Slug appears in alert message
     - Slug auto-selected for analysis

## Test Analysis

1. **Prerequisites**
   - Have a transcript selected or just uploaded

2. **Steps**
   - Confirm "Jira Project Key" field has value (default: KB)
   - Click "Analyze Meeting" button
   - Wait for analysis to complete

3. **Expected Results**
   - Loading indicator appears during analysis
   - Button becomes disabled
   - After ~30-60 seconds (or based on backend):
     - Results section appears below
     - Contains subsections (see below)

## Verify Result Sections

### Meeting Summary
- [ ] Shows narrative summary of meeting
- [ ] Has heading "Meeting Summary"
- [ ] Shows "No summary available." if empty

### Decisions
- [ ] Shows "Decisions" heading
- [ ] Lists each decision with:
  - Description text
  - Source timestamp (if available)
- [ ] Shows "No confirmed decisions were identified." if empty

### Action Items
- [ ] Shows "Action Items" heading
- [ ] Each item displays:
  - Description
  - Owner (or "Not specified")
  - Due Date (or "Not specified")  
  - Source timestamp (if available)
- [ ] Shows "No action items were identified." if empty

### Requirement Candidates
- [ ] Shows "Requirement Candidates" heading
- [ ] Each card shows:
  - Jira type badge (Epic/Story/Task/Bug) with icon
  - Confidence badge (High/Medium/Low)
  - Summary (title)
  - Description
  - Priority (if available)
  - Acceptance criteria list
  - Missing information list
  - Source timestamp
- [ ] Shows "No Jira requirements were recommended." if empty

### Clarifying Questions
- [ ] Shows "Questions to resolve before Jira creation" heading
- [ ] Numbered list of questions
- [ ] Only appears if questions exist

### Jira Recommendation
- [ ] Shows "Jira Recommendation" heading
- [ ] Displays:
  - Status (Recommended/Not Recommended)
  - Suggested Action (CREATE/LINK_EXISTING/CLARIFY/NONE)
  - Reason text
  - Note: "Jira creation will be available after review and approval."
- [ ] No functional buttons (Phase 1 limitation)

## Test Error Scenarios

### Empty Meeting Slug
1. Leave meeting slug empty
2. Click "Analyze Meeting"
3. Expected: Error message "Please select or enter a meeting transcript."

### Empty Project Key
1. Clear Jira Project Key field
2. Click "Analyze Meeting"
3. Expected: Error message "Please enter a Jira project key."

### Oversized Transcript
1. Upload very large audio file (> 50 MB)
2. Try to analyze
3. Expected: Error message about transcript size limit

### File Too Large for Upload
1. Select file > 5 MB for text or > 50 MB for media
2. Expected: Error before upload starts

### Unsupported File Type
1. Select unsupported file (e.g., .docx, .pdf)
2. Expected: Error "Unsupported file type"

### API Failure
1. Turn off backend API
2. Click "Analyze Meeting"
3. Expected: General error message about connection

## Test Theme Support

1. **Light Theme**
   - Click theme toggle (moon icon in header)
   - Check Meeting Intelligence page
   - All colors should be light variants
   - Text should be dark on light backgrounds

2. **Dark Theme**
   - Click theme toggle again
   - All colors should be dark variants
   - Text should be light on dark backgrounds
   - Type badges should have dark backgrounds

## Test Responsive Design

### Desktop (1920px)
- [ ] Page uses full available width (up to 1900px)
- [ ] Content not squeezed
- [ ] Two-column layouts where appropriate

### Tablet (768px)  
- [ ] All sections stack vertically
- [ ] Input fields full width
- [ ] Buttons full width or side-by-side if space

### Mobile (375px)
- [ ] All content visible without horizontal scroll
- [ ] Touch targets at least 44x44px
- [ ] Font sizes readable
- [ ] Form fields properly spaced

## Test Accessibility

### Keyboard Navigation
1. Click on Meeting Intelligence tab
2. Use Tab key to navigate all inputs and buttons
3. Expect: All interactive elements reachable
4. Use Shift+Tab to navigate backwards

### Screen Reader (if available)
1. Use screen reader to navigate page
2. Expect: All form labels announced
3. Expect: All buttons have accessible names
4. Expect: Badges have aria-labels with meaning

## Test State Persistence

1. **Select existing transcript**
2. **Click "Jira Issues" in sidebar**
3. **Click "Meeting Intelligence" again**
4. Expected: Selected transcript still shown, form state preserved

## Expected File Sizes (After Build)

- JavaScript bundle: ~384 KB (gzipped)
- CSS bundle: ~8.5 KB (gzipped)
- No significant size increase from existing app

## Common Issues & Solutions

| Issue | Solution |
|-------|----------|
| Transcripts don't appear in dropdown | Confirm backend has ingested media/text via Admin tab |
| Upload fails silently | Check browser console for specific error message |
| Results don't show | Wait longer, analysis may take 30-60+ seconds depending on transcript length |
| Sidebar doesn't update | Hard refresh browser (Ctrl+Shift+R or Cmd+Shift+R) |
| Dark mode not working | Clear browser cache and refresh |
| Mobile layout broken | Check device pixel ratio, may need to zoom out |

## Phase 2 Features (NOT Implemented Yet)

- ❌ Create Jira issue from recommendation
- ❌ Link to existing Jira issues
- ❌ Export results to PDF/CSV
- ❌ Submit answers to clarifying questions
- ❌ Compare multiple analysis results
- ❌ Save analysis for later review
