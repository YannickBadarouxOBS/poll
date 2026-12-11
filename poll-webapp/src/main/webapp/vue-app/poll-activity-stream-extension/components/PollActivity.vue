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
  <div id="poll-activity">
    <div class="poll-content">
      <div class="question" v-sanitized-html="poll.question"></div>
      <div
        :role="finalResults ? null : (poll.multipleAnswers ? 'group' : 'radiogroup')"
        :aria-label="finalResults ? null : poll.question"
        class="answer-content">
        <!-- An open poll: each option is a radio button (single choice) or a checkbox (multiple answers) -->
        <div
          v-for="(answer, index) in answersPercent"
          :key="index"
          :role="finalResults ? null : controlRole"
          :tabindex="finalResults ? null : 0"
          :aria-checked="finalResults ? null : String(!!answer.voted)"
          :aria-disabled="finalResults || isSpaceMember ? null : 'true'"
          :aria-label="finalResults ? null : answer.description"
          :class="{ voteAnswer: true, 'poll-option-control': !finalResults, [answer.class]: (answer.class) }"
          @click="!finalResults && handleVote(answer)"
          @keydown.enter.space.prevent="!finalResults && handleVote(answer)">
          <template v-if="!finalResults">
            <div v-if="!visibleResults">
              <v-progress-linear
                v-if="isPollCreator"
                :value="answer.percent"
                color="transparent"
                height="20"
                :class="{ 'answer-cant-vote': !isSpaceMember, 'answer': true, 'creator-not-voted': true, selected: answer.voted }"
                rounded>
                <template>
                  <div class="flex d-flex">
                    <v-icon
                      size="14"
                      class="poll-option-icon me-2 my-auto">
                      {{ controlIcon(answer) }}
                    </v-icon>
                    <span
                      v-if="answer.percent"
                      class="vote-percent"
                      v-text="answer.percent"></span>
                    <span
                      class="vote-content text-truncate"
                      :title="answer.description"
                      v-sanitized-html="answer.description"></span>
                  </div>
                </template>
              </v-progress-linear>
              <div
                :style="isPollCreator && 'margin-top: -30px'"
                :title="!isSpaceMember && $t('activity.poll.not.space.member')"
                :class="{ 'answer-cant-vote': !isSpaceMember, 'answer-no-vote no-select': true, active: answer.voted }"
                v-else>
                <v-icon
                  size="14"
                  class="poll-option-icon me-2">
                  {{ controlIcon(answer) }}
                </v-icon>
                <span
                  :class="`vote-content ${isPollCreator && 'vote-content-poll-creator'}`" 
                  v-sanitized-html="answer.description"></span>
              </div>
            </div>
            <div v-else>
              <v-progress-linear
                :value="answer.percent"
                color="transparent"
                height="20"
                :class="{ 'answer': true, selected: answer.voted }"
                rounded>
                <template>
                  <div class="flex d-flex">
                    <v-icon
                      size="14"
                      class="poll-option-icon me-2 my-auto">
                      {{ controlIcon(answer) }}
                    </v-icon>
                    <span
                      v-if="answer.percent"
                      class="vote-percent"
                      v-text="answer.percent"></span>
                    <span
                      class="vote-content text-truncate"
                      :title="answer.description"
                      v-sanitized-html="answer.description"></span>
                  </div>
                </template>
              </v-progress-linear>
            </div>
            <span
              :class="`voteBackground voteBackgroundPollCreator  ${!isSpaceMember && 'poll-creator-non-member'}`"
              :title="!isSpaceMember && $t('activity.poll.not.space.member')"
              :style="{ width: (!visibleResults && isPollCreator) || visibleResults ? fixWidth(answer.percent) : '0%'}"></span>
          </template>

          <template v-else>
            <v-progress-linear
              :value="answer.percent"
              color="transparent"
              height="20"
              class="answer final"
              rounded>
              <template>
                <div class="flex d-flex">
                  <span
                    v-if="answer.percent"
                    class="vote-percent"
                    v-text="answer.percent"></span>
                  <span
                    :class="mostVotes === answer.votes ? 'vote-content-winning text-truncate':'vote-content text-truncate' "
                    :title="answer.description"
                    v-sanitized-html="answer.description"></span>
                </div>
              </template>
            </v-progress-linear>
            <span :class="{ voteBackground: true, selected: mostVotes === answer.votes }" :style="{ width: answer.percent }"></span>
          </template>
        </div>
      </div>
      <div
        v-if="totalVotesShown || settings.length"
        :class="isMobile ? 'flex-column' : 'flex-row'"
        class="poll-settings d-flex text-subtitle">
        <span
          v-if="totalVotesShown"
          class="total-votes"
          v-text="totalVotesFormatted"></span>
        <!-- The settings follow the number of voters, on a second line on mobile -->
        <span
          v-if="totalVotesShown && settings.length && !isMobile"
          class="mx-1"
          aria-hidden="true">·</span>
        <span v-if="settings.length">
          <template v-for="(setting, index) in settings">
            <span
              v-if="index"
              :key="`separator-${setting.key}`"
              class="mx-1"
              aria-hidden="true">·</span>
            <span
              :key="setting.key"
              :class="setting.key"
              v-text="setting.label"></span>
          </template>
        </span>
      </div>
    </div>
  </div>
</template>

<script>
export default {
  props: {
    poll: {
      type: Object,
      default: null,
    },
    showResults: {
      type: Boolean,
      default: false
    },
    showTotalVotes: {
      type: Boolean,
      default: true
    },
    finalResults: {
      type: Boolean,
      default: false
    },
    submitButtonText: {
      type: String,
      default: 'Submit'
    },
    isSpaceMember: {
      type: Boolean,
      default: false,
    },
    isPollCreator: {
      type: Boolean,
      default: false,
    },
  },
  data() {
    return {
      visibleResults: JSON.parse(this.showResults),
    };
  },
  computed: {
    answers() {
      return this.poll && this.poll.options;
    },
    totalVotes() {
      let totalVotes = 0;
      this.answers.filter(answer => {
        if (!isNaN(answer.votes) && answer.votes > 0) {
          totalVotes += parseInt(answer.votes);
        }
      });
      return totalVotes;
    },
    controlRole() {
      return this.poll.multipleAnswers ? 'checkbox' : 'radio';
    },
    // The settings shown under the poll, in the order of the design
    settings() {
      const settings = [];
      if (this.poll.multipleAnswers) {
        settings.push({key: 'poll-multiple-answers', label: this.$t('activity.poll.multipleAnswers')});
      }
      if (this.poll.votesVisible) {
        settings.push({key: 'poll-votes-visible', label: this.$t('activity.poll.votesVisible')});
      }
      return settings;
    },
    totalVotesShown() {
      return this.showTotalVotes && (this.visibleResults || this.finalResults || this.isPollCreator);
    },
    totalVotesFormatted(){
      return this.totalVotes === 1 ? this.$t('activity.poll.single.vote.label',{0: this.totalVotes}) : this.$t('activity.poll.many.votes.label',{0: this.totalVotes});
    },
    mostVotes() {
      let max = 0;
      this.answers.filter(answer => {
        if (!isNaN(answer.votes) && answer.votes > 0 && answer.votes >= max) {
          max = answer.votes;
        }
      });
      return max;
    },
    answersPercent() {
      if (this.totalVotes === 0) {
        return this.answers.map(answer => {
          answer.percent = '0%';
          return answer;
        });
      }
      return this.answers.filter(answer => {
        if (!isNaN(answer.votes) && answer.votes > 0) {
          answer.percent = `${Math.round( (parseInt(answer.votes)/this.totalVotes ) * 100)}%`;
        }
        else {
          answer.percent = '0%';
        }
        return answer;
      });
    },
    isMobile() {
      return this.$vuetify.breakpoint.name === 'xs' || this.$vuetify.breakpoint.name === 'sm';
    },
  },
  methods: {
    fixWidth(percent) {
      // Never below 0: a negative width is ignored by the browser, which then keeps the previous one
      return `${Math.max(0, parseFloat(percent.substring(0, percent.length-1)) - (this.isMobile ? 1 : 0.5))}%`;
    },
    controlIcon(answer) {
      if (this.poll.multipleAnswers) {
        return answer.voted ? 'fas fa-check-square' : 'far fa-square';
      }
      return answer.voted ? 'fas fa-dot-circle' : 'far fa-circle';
    },
    handleVote(answer) {
      if (this.isSpaceMember) {
        this.$emit('submit-vote', answer.id);
      }
    }
  }
};
</script>