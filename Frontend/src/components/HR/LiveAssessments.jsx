import React, { useState, useEffect } from 'react';
import { Trash2, Edit, Eye, AlertTriangle } from 'lucide-react';
import api from '../../services/api';
import './LiveAssessments.css';

const LiveAssessments = ({ hr, refreshTrigger }) => {
  const [assessments, setAssessments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  // Delete Modal State
  const [showDeleteModal, setShowDeleteModal] = useState(false);
  const [testToDelete, setTestToDelete] = useState(null);
  const [isDeleting, setIsDeleting] = useState(false);

  useEffect(() => {
    fetchLiveAssessments();
  }, [refreshTrigger]);

  const fetchLiveAssessments = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await api.get('/hrs/assessments/live', { withCredentials: true });
      setAssessments(res.data.assessments || []);
    } catch (err) {
      setError("Failed to load assessments. Internal Server Error.");
    } finally {
      setLoading(false);
    }
  };

  const initDelete = (assessment) => {
    setTestToDelete(assessment);
    setShowDeleteModal(true);
  };

  const confirmDelete = async () => {
    if (!testToDelete) return;
    setIsDeleting(true);
    try {
      await api.delete(`/hrs/assessments/${encodeURIComponent(testToDelete.subject)}`, { withCredentials: true });
      setAssessments(prev => prev.filter(a => a.subject !== testToDelete.subject));
      setShowDeleteModal(false);
      setTestToDelete(null);
    } catch (err) {
      setError(err.response?.data?.error || "Failed to delete assessment.");
    } finally {
      setIsDeleting(false);
    }
  };

  if (loading) {
     return <div className="la-loading"><span className="spinner-border spinner-border-sm me-2"></span> Loading Assessments...</div>;
  }

  return (
    <div className="la-container">
      <div className="la-header">
        <div>
           <h2>Live Assessments</h2>
           <p>Manage currently active question banks and configurations.</p>
        </div>
      </div>

      {error && <div className="la-alert la-alert-error"><AlertTriangle size={18} /> {error}</div>}

      <div className="la-table-card">
        {assessments.length === 0 ? (
           <div className="la-empty-state">
             <div className="la-empty-icon">📝</div>
             <h3>No Assessments Found</h3>
             <p>Upload a question bank to create your first assessment.</p>
           </div>
        ) : (
          <div className="la-table-responsive">
            <table className="la-table">
              <thead>
                <tr>
                  <th>Test Name (Subject)</th>
                  <th>Sections</th>
                  <th>Total Questions</th>
                  <th>Total Time (Mins)</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {assessments.map((ast, idx) => (
                  <tr key={idx}>
                    <td className="la-fw-600">{ast.subject}</td>
                    <td>
                      <span className="la-badge la-badge-gray">{ast.sectionCount} Sections</span>
                    </td>
                    <td>{ast.totalQuestions} Questions</td>
                    <td>{ast.totalTime} Mins</td>
                    <td><span className="la-badge la-badge-success">Active</span></td>
                    <td>
                      <div className="la-action-btns">
                        <button className="la-btn-icon la-text-danger" onClick={() => initDelete(ast)}>
                           <Trash2 size={18} />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Delete Confirmation Modal */}
      {showDeleteModal && (
        <div className="la-modal-overlay">
          <div className="la-modal-content">
            <div className="la-modal-header la-bg-danger-light">
               <AlertTriangle size={24} className="la-text-danger" />
            </div>
            <div className="la-modal-body">
               <h3>Delete Assessment?</h3>
               <p>Are you sure you want to delete <strong>{testToDelete?.subject}</strong>? This will permanently remove its question bank and section configurations.</p>
               <div className="la-alert la-alert-warning mt-3">
                  <small><strong>Note:</strong> Candidate test history for this subject will be preserved, but new candidates cannot take this test.</small>
               </div>
            </div>
            <div className="la-modal-footer">
               <button className="la-btn la-btn-outline" onClick={() => setShowDeleteModal(false)} disabled={isDeleting}>Cancel</button>
               <button className="la-btn la-btn-danger" onClick={confirmDelete} disabled={isDeleting}>
                 {isDeleting ? 'Deleting...' : 'Yes, Delete'}
               </button>
            </div>
          </div>
        </div>
      )}

    </div>
  );
};

export default LiveAssessments;
