package org.airahub.interophub.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Review rounds (docs/topic-reference-review-rounds-design.md Section 11). */
@Entity
@Table(name = "es_guide_review_answer")
public class EsGuideReviewAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "review_answer_id")
    private Long reviewAnswerId;

    @Column(name = "review_question_id", nullable = false)
    private Long reviewQuestionId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "choice_keys", length = 100)
    private String choiceKeys;

    @Column(name = "other_text", length = 200)
    private String otherText;

    @Column(name = "answer_text", columnDefinition = "TEXT")
    private String answerText;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Long getReviewAnswerId() {
        return reviewAnswerId;
    }

    public void setReviewAnswerId(Long reviewAnswerId) {
        this.reviewAnswerId = reviewAnswerId;
    }

    public Long getReviewQuestionId() {
        return reviewQuestionId;
    }

    public void setReviewQuestionId(Long reviewQuestionId) {
        this.reviewQuestionId = reviewQuestionId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getChoiceKeys() {
        return choiceKeys;
    }

    public void setChoiceKeys(String choiceKeys) {
        this.choiceKeys = choiceKeys;
    }

    public String getOtherText() {
        return otherText;
    }

    public void setOtherText(String otherText) {
        this.otherText = otherText;
    }

    public String getAnswerText() {
        return answerText;
    }

    public void setAnswerText(String answerText) {
        this.answerText = answerText;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
