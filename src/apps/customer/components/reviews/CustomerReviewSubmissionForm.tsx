import React, { useState, useEffect } from 'react';
import { 
  Star, 
  Utensils, 
  Sparkles, 
  ShieldCheck, 
  HeartHandshake, 
  Shield, 
  CheckCircle2, 
  ArrowRight, 
  Clock, 
  Receipt, 
  Home, 
  Loader2, 
  AlertCircle,
  ExternalLink
} from 'lucide-react';
import toast from 'react-hot-toast';
import { 
  OverallExperienceType, 
  RevisitIntentionType, 
  reviewService, 
  maskCustomerName,
  ISatisfactionRatingRecord 
} from '../../../../shared/services/reviewService';
import StarRatingControl from './StarRatingControl';
import OverallExperienceSelector from './OverallExperienceSelector';

interface CustomerReviewSubmissionFormProps {
  tenantId: string;
  orderId: string;
  restaurantName: string;
  restaurantImage?: string;
  googleMapsUrl?: string;
  orderDate?: string;
  tableNumber?: string;
  customerName?: string;
  customerId?: string;
  onSkipReceipt: () => void;
  onFinishHome?: () => void;
}

export const CustomerReviewSubmissionForm: React.FC<CustomerReviewSubmissionFormProps> = ({
  tenantId,
  orderId,
  restaurantName,
  restaurantImage,
  googleMapsUrl,
  orderDate,
  tableNumber,
  customerName,
  customerId,
  onSkipReceipt,
  onFinishHome
}) => {
  // Form State
  const [overallExperience, setOverallExperience] = useState<OverallExperienceType>('Excellent');
  const [foodRating, setFoodRating] = useState<number>(5);
  const [serviceRating, setServiceRating] = useState<number>(5);
  const [cleanlinessRating, setCleanlinessRating] = useState<number>(5);
  const [ambienceRating, setAmbienceRating] = useState<number>(5);
  const [comments, setComments] = useState<string>('');
  const [isAnonymous, setIsAnonymous] = useState<boolean>(false);
  const [revisitIntention, setRevisitIntention] = useState<RevisitIntentionType>('Yes');

  // Submission & Validation States
  const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
  const [isSuccess, setIsSuccess] = useState<boolean>(false);
  const [submittedReview, setSubmittedReview] = useState<ISatisfactionRatingRecord | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [alreadyReviewed, setAlreadyReviewed] = useState<boolean>(false);
  const [isCheckingExisting, setIsCheckingExisting] = useState<boolean>(true);

  // Maximum characters for comments
  const MAX_COMMENT_LENGTH = 500;

  // Masked name preview for anonymous option
  const maskedNamePreview = maskCustomerName(customerName || 'Table Guest');

  // Check if an existing review has already been submitted for this order
  useEffect(() => {
    let isMounted = true;
    const checkDuplicate = async () => {
      if (!tenantId || !orderId) {
        setIsCheckingExisting(false);
        return;
      }
      try {
        const existing = await reviewService.getExistingReviewForOrder(tenantId, orderId);
        if (isMounted) {
          if (existing) {
            setAlreadyReviewed(true);
            setSubmittedReview(existing);
          }
          setIsCheckingExisting(false);
        }
      } catch (err) {
        if (isMounted) setIsCheckingExisting(false);
      }
    };

    checkDuplicate();
    return () => {
      isMounted = false;
    };
  }, [tenantId, orderId]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isSubmitting || alreadyReviewed) return;

    setErrorMessage(null);

    // Validation
    const validation = reviewService.validateReviewPayload({
      tenantId,
      orderId,
      overallExperience,
      categoryScores: {
        foodQuality: foodRating,
        service: serviceRating,
        cleanliness: cleanlinessRating,
        ambience: ambienceRating
      },
      comments,
      isAnonymous,
      revisitIntention,
      customerName,
      customerId,
      tableNumber,
      restaurantName
    });

    if (!validation.isValid) {
      setErrorMessage(validation.error || 'Please fill out all required fields.');
      toast.error(validation.error || 'Please check your inputs.');
      return;
    }

    setIsSubmitting(true);

    try {
      const starRating = reviewService.mapOverallToScore(overallExperience);
      const res = await reviewService.submitReview({
        tenantId,
        orderId,
        overallExperience,
        starRating,
        categoryScores: {
          foodQuality: foodRating,
          service: serviceRating,
          cleanliness: cleanlinessRating,
          ambience: ambienceRating
        },
        comments,
        isAnonymous,
        revisitIntention,
        customerName: customerName || 'Table Guest',
        customerId,
        tableNumber,
        restaurantName
      });

      if (res.success) {
        toast.success('Thank you! Your dining review was published.');
        setSubmittedReview({
          id: res.reviewId,
          orderId,
          tenantId,
          tableNumber: tableNumber || 'Walk-in',
          restaurantName,
          rating: overallExperience,
          starRating,
          foodQuality: foodRating,
          service: serviceRating,
          serviceSpeed: serviceRating,
          cleanliness: cleanlinessRating,
          ambience: ambienceRating,
          notes: comments.trim() || 'No additional comments provided.',
          comments: comments.trim() || 'No additional comments provided.',
          feedback: comments.trim() || 'No additional comments provided.',
          isAnonymous,
          submittedByName: customerName || 'Table Guest',
          publicCustomerName: isAnonymous ? maskedNamePreview : customerName || 'Table Guest',
          revisitIntention,
          repeatCustomer: revisitIntention === 'Yes',
          isPositive: starRating >= 4,
          isComplaint: starRating <= 2,
          status: 'Published',
          submittedAt: new Date().toISOString(),
          createdAt: new Date().toISOString()
        });
        setIsSuccess(true);
      } else {
        setErrorMessage(res.error || 'Failed to submit review.');
        toast.error(res.error || 'Submission failed.');
      }
    } catch (err: any) {
      const msg = err?.message || 'An unexpected error occurred while saving your review.';
      setErrorMessage(msg);
      toast.error(msg);
    } finally {
      setIsSubmitting(false);
    }
  };

  // 1. Initial Loading Skeleton
  if (isCheckingExisting) {
    return (
      <div className="bg-white border border-[#E5E7EB] rounded-3xl p-8 max-w-xl mx-auto space-y-4 animate-pulse shadow-xs">
        <div className="h-6 bg-slate-100 rounded w-1/2 mx-auto" />
        <div className="h-4 bg-slate-100 rounded w-1/3 mx-auto" />
        <div className="h-32 bg-slate-50 rounded-2xl" />
        <div className="h-20 bg-slate-50 rounded-2xl" />
      </div>
    );
  }

  // 2. Already Reviewed State
  if (alreadyReviewed && submittedReview) {
    return (
      <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 sm:p-8 max-w-xl mx-auto space-y-6 shadow-sm text-center">
        <div className="w-16 h-16 bg-emerald-50 border border-emerald-200 text-emerald-600 rounded-2xl flex items-center justify-center mx-auto shadow-2xs">
          <CheckCircle2 className="w-8 h-8" />
        </div>

        <div className="space-y-1.5">
          <h2 className="text-2xl font-display font-extrabold text-[#111827]">
            Review Already Submitted
          </h2>
          <p className="text-xs text-[#6B7280] leading-relaxed max-w-sm mx-auto">
            You've already shared feedback for this order at {restaurantName}. Your valuable rating is published to help other diners!
          </p>
        </div>

        {/* Card showing their submitted review */}
        <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl text-left space-y-2.5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-extrabold text-[#111827]">Your Rating</span>
            <div className="flex items-center space-x-1">
              {[1, 2, 3, 4, 5].map((star) => (
                <Star
                  key={star}
                  className={`w-3.5 h-3.5 ${
                    star <= (submittedReview.starRating || 5)
                      ? 'text-[#F4B942] fill-[#F4B942]'
                      : 'text-[#E5E7EB]'
                  }`}
                />
              ))}
            </div>
          </div>
          {submittedReview.notes && (
            <p className="text-xs text-[#6B7280] italic">"{submittedReview.notes}"</p>
          )}
          <div className="text-[11px] text-[#9E9E9E] pt-1">
            Order #{orderId.replace(/^ORD-/i, '')} · {submittedReview.isAnonymous ? 'Submitted Anonymously' : 'Public Review'}
          </div>
        </div>

        {(submittedReview.starRating || 5) >= 4 && (
          <div className="p-4 rounded-2xl bg-amber-50 border border-amber-200 text-left space-y-2">
            <p className="text-xs font-extrabold text-amber-950">
              Loved dining with {restaurantName}? Share your {submittedReview.starRating || 5}★ review on Google!
            </p>
            <a
              href={googleMapsUrl?.trim() || `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(restaurantName)}`}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center justify-center gap-1.5 w-full py-2.5 px-4 rounded-xl bg-white hover:bg-amber-100/70 border border-amber-300 text-amber-950 text-xs font-extrabold transition-colors"
            >
              <ExternalLink className="w-3.5 h-3.5 text-amber-600" />
              <span>Share on Google Reviews</span>
            </a>
          </div>
        )}

        <div className="space-y-2 pt-2">
          <button
            type="button"
            onClick={onSkipReceipt}
            className="w-full py-3 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold rounded-xl transition-all shadow-md shadow-[#16A34A]/20 cursor-pointer flex items-center justify-center gap-1.5"
          >
            <Receipt className="w-4 h-4" />
            <span>View Order Receipt</span>
          </button>
          {onFinishHome && (
            <button
              type="button"
              onClick={onFinishHome}
              className="w-full py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827] text-xs font-bold rounded-xl transition-colors cursor-pointer flex items-center justify-center gap-1.5"
            >
              <Home className="w-4 h-4 text-[#6B7280]" />
              <span>Return to Restaurant Home</span>
            </button>
          )}
        </div>
      </div>
    );
  }

  // 3. Post-Submission Success Screen
  if (isSuccess && submittedReview) {
    return (
      <div className="bg-white border border-[#E5E7EB] rounded-3xl p-6 sm:p-8 max-w-xl mx-auto space-y-6 shadow-sm text-center">
        <div className="w-16 h-16 bg-emerald-50 border border-emerald-200 text-emerald-600 rounded-3xl flex items-center justify-center mx-auto shadow-2xs animate-bounce">
          <CheckCircle2 className="w-8 h-8" />
        </div>

        <div className="space-y-1.5">
          <h2 className="text-2xl font-display font-extrabold text-[#111827]">
            Thank You for Your Feedback!
          </h2>
          <p className="text-xs text-[#6B7280] leading-relaxed max-w-sm mx-auto">
            Your review helps {restaurantName} maintain top-tier kitchen craft and service hospitality.
          </p>
        </div>

        {/* Snapshot of their review */}
        <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl text-left space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-bold text-[#111827] font-display">
              {submittedReview.rating} Experience
            </span>
            <div className="flex items-center space-x-0.5">
              {[1, 2, 3, 4, 5].map((star) => (
                <Star
                  key={star}
                  className={`w-3.5 h-3.5 ${
                    star <= (submittedReview.starRating || 5)
                      ? 'text-[#F4B942] fill-[#F4B942]'
                      : 'text-[#E5E7EB]'
                  }`}
                />
              ))}
            </div>
          </div>
          {submittedReview.notes && (
            <p className="text-xs text-[#6B7280] italic">"{submittedReview.notes}"</p>
          )}
          <div className="flex items-center justify-between text-[11px] text-[#9E9E9E] pt-1 border-t border-[#E5E7EB]/60">
            <span>Name shown: <strong className="text-[#111827]">{submittedReview.publicCustomerName}</strong></span>
            <span>{submittedReview.revisitIntention === 'Yes' ? 'Would visit again ✓' : ''}</span>
          </div>
        </div>

        {(submittedReview.starRating || 5) >= 4 && (
          <div className="p-4 rounded-2xl bg-amber-50 border border-amber-200 text-left space-y-2">
            <p className="text-xs font-extrabold text-amber-950">
              Loved dining with {restaurantName}? Share your {submittedReview.starRating || 5}★ review on Google!
            </p>
            <a
              href={googleMapsUrl?.trim() || `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(restaurantName)}`}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center justify-center gap-1.5 w-full py-2.5 px-4 rounded-xl bg-white hover:bg-amber-100/70 border border-amber-300 text-amber-950 text-xs font-extrabold transition-colors"
            >
              <ExternalLink className="w-3.5 h-3.5 text-amber-600" />
              <span>Share on Google Reviews</span>
            </a>
          </div>
        )}

        <div className="space-y-2.5 pt-2">
          <button
            type="button"
            onClick={onSkipReceipt}
            className="w-full py-3.5 bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-extrabold rounded-xl transition-all shadow-md shadow-[#16A34A]/20 cursor-pointer flex items-center justify-center gap-1.5"
          >
            <Receipt className="w-4 h-4" />
            <span>View Final Receipt</span>
          </button>
          {onFinishHome && (
            <button
              type="button"
              onClick={onFinishHome}
              className="w-full py-2.5 bg-white border border-[#E5E7EB] hover:border-[#16A34A]/50 text-[#111827] text-xs font-bold rounded-xl transition-colors cursor-pointer flex items-center justify-center gap-1.5"
            >
              <Home className="w-4 h-4 text-[#6B7280]" />
              <span>Finish & Return Home</span>
            </button>
          )}
        </div>
      </div>
    );
  }

  // 4. Main Submission Form
  return (
    <form 
      onSubmit={handleSubmit}
      className="bg-white border border-[#E5E7EB] rounded-3xl p-6 sm:p-8 max-w-xl mx-auto space-y-6 shadow-sm text-left"
    >
      {/* A. PAGE HEADER */}
      <div className="pb-5 border-b border-[#E5E7EB] space-y-3">
        <div className="flex items-center justify-between gap-3">
          <div className="space-y-1">
            <h2 className="text-xl sm:text-2xl font-display font-extrabold text-[#111827]">
              Rate Your Dining Experience
            </h2>
            <p className="text-xs text-[#6B7280]">
              Your feedback helps us serve you better.
            </p>
          </div>

          {/* Restaurant logo / icon */}
          <div className="w-12 h-12 rounded-2xl bg-[#FFFFFF] border border-[#E5E7EB] overflow-hidden flex items-center justify-center shrink-0 text-[#16A34A] font-extrabold font-display shadow-2xs">
            {restaurantImage ? (
              <img src={restaurantImage} alt={restaurantName} className="w-full h-full object-cover" />
            ) : (
              <span>{restaurantName.charAt(0).toUpperCase()}</span>
            )}
          </div>
        </div>

        {/* Order details chip */}
        <div className="flex flex-wrap items-center gap-2 pt-1 text-xs text-[#6B7280] font-semibold">
          <span className="text-[#111827] font-bold">{restaurantName}</span>
          <span>•</span>
          <span>Order #{orderId.replace(/^ORD-/i, '')}</span>
          {orderDate && (
            <>
              <span>•</span>
              <span className="flex items-center gap-1 font-normal text-[#9E9E9E]">
                <Clock className="w-3 h-3 text-[#16A34A]" /> {orderDate}
              </span>
            </>
          )}
          {tableNumber && tableNumber !== 'Walk-in' && (
            <>
              <span>•</span>
              <span className="px-2 py-0.5 bg-[#FFFFFF] border border-[#E5E7EB] text-[#16A34A] rounded-full text-[10px] font-bold">
                Table {tableNumber.replace(/^TBL-/i, '')}
              </span>
            </>
          )}
        </div>
      </div>

      {/* Error banner if submission failed */}
      {errorMessage && (
        <div className="p-3.5 bg-red-50 border border-red-200 rounded-2xl text-xs text-red-700 flex items-start gap-2.5">
          <AlertCircle className="w-4 h-4 shrink-0 text-red-600 mt-0.5" />
          <span>{errorMessage}</span>
        </div>
      )}

      {/* B. OVERALL EXPERIENCE RATING */}
      <OverallExperienceSelector
        value={overallExperience}
        onChange={setOverallExperience}
      />

      {/* C. CATEGORY RATINGS (Separate 5-star controls) */}
      <div className="space-y-3 pt-1">
        <label className="text-xs font-extrabold uppercase tracking-wider text-[#6B7280] block">
          Rate by Category
        </label>
        
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 bg-[#FFFCF9] border border-[#E5E7EB] rounded-2xl p-4 sm:p-5">
          <StarRatingControl
            label="Food Quality"
            value={foodRating}
            onChange={setFoodRating}
            id="cat-food-quality"
            required
          />

          <StarRatingControl
            label="Service & Hospitality"
            value={serviceRating}
            onChange={setServiceRating}
            id="cat-service"
            required
          />

          <StarRatingControl
            label="Cleanliness & Hygiene"
            value={cleanlinessRating}
            onChange={setCleanlinessRating}
            id="cat-cleanliness"
            required
          />

          <StarRatingControl
            label="Dining Ambience"
            value={ambienceRating}
            onChange={setAmbienceRating}
            id="cat-ambience"
            required
          />
        </div>
      </div>

      {/* D. WRITTEN REVIEW */}
      <div className="space-y-2 pt-1">
        <div className="flex items-center justify-between">
          <label 
            htmlFor="written-review-comments"
            className="text-xs font-extrabold uppercase tracking-wider text-[#6B7280] block"
          >
            Share Your Experience
          </label>
          <span className={`text-[11px] font-mono ${
            comments.length > MAX_COMMENT_LENGTH ? 'text-red-600 font-bold' : 'text-[#6B7280]'
          }`}>
            {comments.length} / {MAX_COMMENT_LENGTH} characters
          </span>
        </div>

        <textarea
          id="written-review-comments"
          value={comments}
          onChange={(e) => setComments(e.target.value)}
          maxLength={MAX_COMMENT_LENGTH}
          rows={3}
          placeholder="Tell us what you enjoyed or how we could improve..."
          className="w-full bg-white border border-[#E5E7EB] focus:border-[#16A34A] focus:ring-1 focus:ring-[#16A34A] rounded-2xl p-3.5 text-xs text-[#111827] placeholder-[#6B7280]/60 outline-none resize-none transition-all shadow-2xs"
        />
      </div>

      {/* E. ANONYMOUS REVIEW OPTION */}
      <div className="p-4 bg-[#FFFFFF] border border-[#E5E7EB] rounded-2xl space-y-2">
        <label className="flex items-start space-x-2.5 cursor-pointer">
          <input
            type="checkbox"
            id="anonymous-review-checkbox"
            checked={isAnonymous}
            onChange={(e) => setIsAnonymous(e.target.checked)}
            className="w-4 h-4 mt-0.5 accent-[#16A34A] rounded cursor-pointer"
          />
          <div className="space-y-0.5">
            <span className="text-xs font-extrabold text-[#111827] block">
              Submit my review anonymously
            </span>
            <p className="text-[11px] text-[#6B7280] leading-relaxed">
              {isAnonymous ? (
                <>Your name will be publicly shown as <strong className="text-[#16A34A] font-mono">{maskedNamePreview}</strong>. The review remains linked to your order internally for authentic verification.</>
              ) : (
                <>Your display name will appear alongside your published review. Check this box if you prefer a masked identity.</>
              )}
            </p>
          </div>
        </label>
      </div>

      {/* F. REVISIT INTENTION */}
      <div className="space-y-2 pt-1">
        <label className="text-xs font-extrabold uppercase tracking-wider text-[#6B7280] block">
          Would you visit this restaurant again?
        </label>

        <div className="grid grid-cols-3 gap-2">
          {(['Yes', 'Maybe', 'No'] as const).map((choice) => {
            const isSelected = revisitIntention === choice;
            return (
              <button
                key={choice}
                type="button"
                onClick={() => setRevisitIntention(choice)}
                className={`py-2.5 px-3 rounded-xl border text-xs font-extrabold transition-all cursor-pointer ${
                  isSelected
                    ? 'bg-[#16A34A] text-white border-[#16A34A] shadow-sm'
                    : 'bg-white border-[#E5E7EB] text-[#111827] hover:bg-[#FFFFFF]'
                }`}
              >
                {choice === 'Yes' && '✓ '}
                {choice}
              </button>
            );
          })}
        </div>
      </div>

      {/* G. SUBMIT BUTTON & H. SKIP OPTION */}
      <div className="space-y-2.5 pt-3 border-t border-[#E5E7EB]">
        <button
          type="submit"
          disabled={isSubmitting || comments.length > MAX_COMMENT_LENGTH}
          className="w-full py-3.5 bg-[#16A34A] hover:bg-[#166534] disabled:bg-slate-300 disabled:cursor-not-allowed text-white text-xs font-extrabold rounded-xl transition-all shadow-md shadow-[#16A34A]/20 cursor-pointer flex items-center justify-center gap-2"
        >
          {isSubmitting ? (
            <>
              <Loader2 className="w-4 h-4 animate-spin" />
              <span>Saving Review...</span>
            </>
          ) : (
            <span>Submit Review</span>
          )}
        </button>

        <button
          type="button"
          onClick={onSkipReceipt}
          className="w-full py-2.5 text-xs font-bold text-[#6B7280] hover:text-[#111827] transition-colors cursor-pointer flex items-center justify-center gap-1"
        >
          <span>Skip & View Receipt</span>
          <ArrowRight className="w-3.5 h-3.5" />
        </button>
      </div>
    </form>
  );
};

export default CustomerReviewSubmissionForm;
