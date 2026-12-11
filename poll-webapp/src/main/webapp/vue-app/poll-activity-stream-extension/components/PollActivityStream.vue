<!--
This file is part of the Meeds project (https://meeds.io/).
 
Copyright (C) 2022 Meeds Association contact@meeds.io
 
This program is free software; you can redistribute it and/or
modify it under the terms of the GNU Lesser General Public
License as published by the Free Software Foundation; either
version 3 of the License, or (at your option) any later version.
This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
Lesser General Public License for more details.
 
You should have received a copy of the GNU Lesser General Public License
along with this program; if not, write to the Free Software Foundation,
Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
-->
<template>
  <div id="poll-activity-stream" v-if="poll">
    <v-card
      :loading="loading"
      class="border-color card-border-radius my-3 pa-5"
      outlined>
      <poll-activity
        v-if="!loading"
        :poll="poll"
        :show-results="showResults"
        :final-results="finalResults"
        :is-space-member="isSpaceMember"
        :is-poll-creator="isPollCreator"
        @submit-vote="submitVote" />
    </v-card>
    <div
      class="votes-remaining-state text-subtitle"
      v-text="remainingTime">
    </div>
  </div>
</template>

<script>

export default {
  props: {
    activity: {
      type: Object,
      default: null,
    },
  },
  data: () => ({
    poll: null,
    loading: false,
  }),
  computed: {
    remainingTime() {
      const nowDateTime = new Date().getTime();
      const endDateTime = this.poll && this.poll.endDateTime;
      const days = this.$pollUtils.getRemainingDate.inDays(nowDateTime, endDateTime);
      const hours = this.$pollUtils.getRemainingDate.inHours(nowDateTime, endDateTime) - this.$pollUtils.getRemainingDate.inDays(nowDateTime, endDateTime)*24;
      const minutes = this.$pollUtils.getRemainingDate.inMinutes(nowDateTime, endDateTime) - this.$pollUtils.getRemainingDate.inHours(nowDateTime, endDateTime)*60;
      return this.finalResults ? this.$t('activity.poll.expired') : this.$t('activity.poll.remaining',{0: days, 1: hours, 2: minutes});
    },
    templateParams() {
      return this.activity && this.activity.templateParams;
    },
    pollId() {
      return this.templateParams && this.templateParams.pollId;
    },
    activityId() {
      return this.activity && this.activity.id;
    },
    showResults() {
      return this.poll && this.poll.options && this.poll.options.some(option => option.voted);
    },
    finalResults() {
      return this.poll && this.poll.endDateTime < new Date().getTime();
    },
    isSpaceMember() {
      return this.activity && this.activity.activityStream && this.activity.activityStream.space && this.activity.activityStream.space.isMember;
    },
    isPollCreator() {
      return this.poll && this.poll.creator && this.poll.creator === eXo.env.portal.userName;
    }
  },
  created() {
    if (this.pollId) {
      this.retrievePoll();
    }
  },
  methods: {
    retrievePoll() {
      this.loading = true;
      this.$pollService.getPollById(this.pollId)
        .then(poll => {
          this.poll = poll;
          if (!this.poll) {
            this.$root.$emit('activity-extension-abort', this.activityId);
          }
          return this.$nextTick();
        })
        .catch(() => this.$root.$emit('activity-extension-abort', this.activityId))
        .finally(() => this.loading = false);
    },
    submitVote(optionId) {
      // The whole new selection: the clicked option on a single choice poll, toggled on a multiple answers one
      const selected = this.poll.options.filter(option => option.voted).map(option => option.id);
      let selection = [optionId];
      if (this.poll.multipleAnswers) {
        selection = selected.includes(optionId) ? selected.filter(id => id !== optionId) : [...selected, optionId];
      }
      // Shown at once, then replaced by the poll as the server now has it
      this.poll.options.forEach(option => option.voted = selection.includes(option.id));
      this.$pollService.updateVote(this.pollId, selection)
        .then(poll => this.poll = poll)
        .catch(error => {
          const errorLabel = `poll.error.${error?.code}`;
          const message = error?.code && this.$te(errorLabel) ? this.$t(errorLabel) : this.$t('activity.poll.errorSubmittingVote');
          this.$root.$emit('alert-message', message, 'error');
          // Back to the selection the server has
          this.retrievePoll();
        });
    }
  }
};
</script>