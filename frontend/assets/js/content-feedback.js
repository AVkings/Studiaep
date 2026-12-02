/* One required rating and written review per viewer and lesson. */
(function () {
  var ui = window.SK && window.SK.ui;
  var api = window.SK && window.SK.api;
  var guestKey = "sk_feedback_guest";
  var active = false;
  var timer = null;
  var remaining = 0;
  var dueAt = 0;
  var guestId = "";

  function getGuestId() {
    if (guestId) return guestId;
    try { guestId = localStorage.getItem(guestKey) || ""; } catch (e) {}
    if (!/^[A-Za-z0-9_-]{20,80}$/.test(guestId)) {
      var bytes = new Uint8Array(20);
      if (window.crypto && window.crypto.getRandomValues) window.crypto.getRandomValues(bytes);
      else for (var i = 0; i < bytes.length; i++) bytes[i] = Math.floor(Math.random() * 256);
      guestId = Array.prototype.map.call(bytes, function (x) { return x.toString(16).padStart(2, "0"); }).join("");
      try { localStorage.setItem(guestKey, guestId); } catch (e) {}
    }
    return guestId;
  }

  function makePayload(item) {
    return {
      courseId: String(item.courseId || ""),
      contentId: String(item.contentId || ""),
      title: String(item.title || document.title || "").slice(0, 160),
      guestId: getGuestId()
    };
  }

  function pauseTimer() {
    if (!timer) return;
    clearTimeout(timer);
    timer = null;
    remaining = Math.max(0, dueAt - Date.now());
  }

  function armTimer(payload) {
    if (!active || timer || document.visibilityState === "hidden") return;
    dueAt = Date.now() + remaining;
    timer = setTimeout(function () { timer = null; showPrompt(payload); }, remaining);
  }

  function showPrompt(payload) {
    if (!active || document.visibilityState === "hidden" || !ui) return;
    var rating = 0;
    var dialog = ui.modal(
      '<span class="kicker">Lesson feedback</span>' +
      '<h3 style="margin:.5rem 0 .35rem">Rate this lesson</h3>' +
      '<p class="muted" style="margin:0 0 .75rem;font-size:.86rem">Share a rating and a short note before continuing.</p>' +
      '<div class="stars" role="radiogroup" aria-label="Rating out of 5">' +
        [1, 2, 3, 4, 5].map(function (value) {
          return '<button type="button" class="star" data-v="' + value + '" aria-label="' + value + ' out of 5">' + value + '</button>';
        }).join("") +
      '</div>' +
      '<div class="mono muted" id="content-feedback-rating" style="font-size:.68rem;margin-top:.25rem">Choose a rating</div>' +
      '<label class="field" for="content-feedback-comment" style="margin-top:.75rem">Your feedback</label>' +
      '<textarea class="input" id="content-feedback-comment" rows="3" maxlength="500" placeholder="What worked well or should improve?"></textarea>' +
      '<div class="muted" id="content-feedback-error" role="status" style="min-height:1.2rem;font-size:.75rem;margin-top:.3rem"></div>' +
      '<button class="btn btn-primary btn-sm" id="content-feedback-send" disabled style="margin-top:.5rem">Submit and continue</button>',
      { locked: true }
    );
    if (!dialog) return;

    var send = dialog.querySelector("#content-feedback-send");
    var comment = dialog.querySelector("#content-feedback-comment");
    var error = dialog.querySelector("#content-feedback-error");
    function updateReady() {
      send.disabled = !rating || comment.value.trim().length < 3;
    }
    dialog.querySelectorAll(".star").forEach(function (star) {
      star.addEventListener("click", function () {
        rating = Number(star.dataset.v);
        dialog.querySelectorAll(".star").forEach(function (item) {
          item.classList.toggle("on", Number(item.dataset.v) <= rating);
        });
        dialog.querySelector("#content-feedback-rating").textContent = rating + " / 5";
        updateReady();
      });
    });
    comment.addEventListener("input", updateReady);
    send.addEventListener("click", async function () {
      if (send.disabled) return;
      send.disabled = true;
      send.textContent = "Submitting…";
      error.textContent = "";
      try {
        await api.contentFeedback("submit", Object.assign({}, payload, {
          rating: rating,
          comment: comment.value.trim()
        }));
        active = false;
        ui.closeModal();
        ui.toast("Feedback submitted", "Thank you for helping improve this lesson");
      } catch (e) {
        error.textContent = e.message || "Could not submit feedback";
        send.textContent = "Submit and continue";
        updateReady();
      }
    });
  }

  async function start(item) {
    if (active || !api || !ui || !item || !item.courseId || !item.contentId) return;
    active = true;
    var payload = makePayload(item);
    try {
      var status = await api.contentFeedback("status", payload);
      if (status && status.submitted) { active = false; return; }
    } catch (e) {
      active = false;
      console.error("Could not check lesson feedback status", e);
      return;
    }
    remaining = 2 * 60 * 1000 + Math.floor(Math.random() * 4 * 60 * 1000);
    document.addEventListener("visibilitychange", function () {
      if (document.visibilityState === "hidden") pauseTimer();
      else armTimer(payload);
    });
    armTimer(payload);
  }

  window.SK = window.SK || {};
  window.SK.contentFeedback = { start: start };
})();
