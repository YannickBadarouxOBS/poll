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
  <exo-drawer
    ref="createPollDrawer"
    id="createPollDrawer"
    :right="!$vuetify.rtl"
    allow-expand
    disable-pull-to-refresh>
    <template slot="title">
      <div class="createPollDrawerHeader">
        <span>{{ $t('composer.poll.create.drawer.label') }}</span>
      </div>
    </template>
    <template slot="content">
      <div class="pt-0 pa-5 my-5 createPollDrawerContent">
        <v-form
          class="flex"
          flat>
          <v-list
            class="d-flex flex-column"
            dense>
            <v-list-item
              class="px-0"
              dense>
              <extended-textarea
                v-model.trim="poll.question"
                rows="5"
                row-height="15"
                :max-length="MAX_LENGTH"
                :placeholder="questionPlaceholder"
                class="custom-poll-textarea pt-0 mb-3" />
            </v-list-item>
            
            <v-list-item
              v-for="(option, index) in options"
              :key="option.id"
              class="px-0"
              dense>
              <extended-textarea
                v-model.trim="option.data"
                rows="1"
                row-height="15"
                :max-length="MAX_LENGTH"
                class="custom-poll-textarea poll-option-field pt-0 mb-3 flex-grow-1"
                :placeholder="$t(`composer.poll.create.drawer.field.option${!option.required ? '.optional' : ''}`, {0: index + 1})" />
              <v-btn
                v-if="!option.required"
                :aria-label="$t('composer.poll.create.drawer.action.removeOption', {0: index + 1})"
                :title="$t('composer.poll.create.drawer.action.removeOption', {0: index + 1})"
                class="poll-option-remove ms-2 mb-3"
                icon
                @click="removeOption(index)">
                <v-icon small>fas fa-times</v-icon>
              </v-btn>
              <span
                v-else
                class="poll-option-remove-slot ms-2 mb-3"></span>
            </v-list-item>

            <v-list-item
              class="px-0 d-flex justify-space-between"
              aria-live="polite"
              dense>
              <template v-if="canAddOption">
                <v-btn
                  class="poll-option-add px-0"
                  color="primary"
                  text
                  @click="addOption">
                  <v-icon small class="me-2">fas fa-plus</v-icon>
                  {{ $t('composer.poll.create.drawer.action.addOption') }}
                </v-btn>
                <span class="poll-option-limit text-subtitle">
                  {{ $t('composer.poll.create.drawer.optionsLimit') }}
                </span>
              </template>
              <span
                v-else
                class="poll-option-max-reached text-subtitle">
                {{ $t('composer.poll.create.drawer.maxOptionsReached') }}
              </span>
            </v-list-item>

            <v-list-item
              class="px-0"
              dense>
              <v-radio-group
                v-model="poll.votesVisible"
                class="poll-votes-visibility mt-5 mb-0 pt-0"
                hide-details>
                <template #label>
                  <span class="text-body font-weight-bold">
                    {{ $t('composer.poll.create.drawer.field.votesVisibility.label') }}
                  </span>
                </template>
                <v-radio
                  id="pollVotesAnonymous"
                  :value="false"
                  class="align-start mt-2">
                  <template #label>
                    <div class="d-flex flex-column">
                      <span class="text-body">{{ $t('composer.poll.create.drawer.field.votesVisibility.anonymous') }}</span>
                      <span class="text-subtitle">{{ $t('composer.poll.create.drawer.field.votesVisibility.anonymous.subtitle') }}</span>
                    </div>
                  </template>
                </v-radio>
                <v-radio
                  id="pollVotesVisible"
                  :value="true"
                  class="align-start">
                  <template #label>
                    <div class="d-flex flex-column">
                      <span class="text-body">{{ $t('composer.poll.create.drawer.field.votesVisibility.visible') }}</span>
                      <span class="text-subtitle">{{ $t('composer.poll.create.drawer.field.votesVisibility.visible.subtitle') }}</span>
                    </div>
                  </template>
                </v-radio>
              </v-radio-group>
            </v-list-item>

            <v-list-item
              class="px-0 mt-4"
              dense>
              <div class="d-flex align-center flex-grow-1">
                <label
                  for="pollMultipleAnswers"
                  class="d-flex flex-column flex-grow-1 text-start">
                  <span class="text-body">{{ $t('composer.poll.create.drawer.field.multipleAnswers.label') }}</span>
                  <span class="text-subtitle">{{ $t('composer.poll.create.drawer.field.multipleAnswers.subtitle') }}</span>
                </label>
                <v-switch
                  id="pollMultipleAnswers"
                  v-model="poll.multipleAnswers"
                  class="poll-multiple-answers mt-0 pt-0 ms-4"
                  hide-details />
                <!-- Its right edge lines up with the option fields -->
                <span class="poll-option-remove-slot ms-2"></span>
              </div>
            </v-list-item>

            <v-list-item
              class="px-0"
              dense>
              <label
                for="pollSelectedDuration"
                class="text-body font-weight-bold mb-3 mt-5">
                {{ $t('composer.poll.create.drawer.field.duration.label') }}
              </label>
            </v-list-item>

            <v-list-item
              class="px-0"
              dense>
              <select
                id="pollSelectedDuration"
                v-model="poll.duration"
                class="ignore-vuetify-classes poll-select-duration flex-grow-1">
                <option value="1day">{{ $t('composer.poll.create.drawer.field.duration.oneDay') }}</option>
                <option value="1week">{{ $t('composer.poll.create.drawer.field.duration.oneWeek') }}</option>
                <option value="custom">{{ $t('composer.poll.create.drawer.field.duration.customDate') }}</option>
              </select>
            </v-list-item>
            <template v-if="isCustomDuration">
              <v-list-item
                class="px-0 mt-2"
                dense>
                <!-- No label around it: the calendar opens inside, and a click on its blank parts
                     would reach the field and close it. The placeholder names the field. -->
                <div class="poll-end-date flex-grow-1">
                  <date-picker
                    v-model="endDay"
                    :placeholder="$t('composer.poll.create.drawer.field.duration.endDate')"
                    :min-value="today"
                    :max-value="maxEndDay"
                    return-iso />
                </div>
              </v-list-item>
              <v-list-item
                class="px-0"
                dense>
                <span class="text-subtitle">
                  {{ $t('composer.poll.create.drawer.field.duration.customDate.hint') }}
                </span>
              </v-list-item>
            </template>
          </v-list>
        </v-form>
      </div>
    </template>
    <template slot="footer">
      <div class="d-flex my-2 flex-row justify-end">
        <v-btn
          class="mx-5 px-8 btn"
          button
          large
          @click="closeDrawer">
          {{ closeButton }}
        </v-btn>
        <v-btn
          class="px-8 primary btn no-box-shadow"
          button
          large
          :disabled="disableCreatePoll"
          @click="createPoll">
          {{ submitButton }}
        </v-btn>
      </div>
    </template>
  </exo-drawer>
</template>

<script>
export default {

  data() {
    return {
      MAX_LENGTH: 1000,
      MIN_OPTIONS: 2,
      MAX_OPTIONS: 10,
      poll: {},
      endDay: null,
      today: null,
      maxEndDay: null,
      options: [],
      pollCreated: false,
      activityToolbarAction: false
    };
  },
  props: {
    savedPoll: {
      type: Object,
      default: null
    }
  },
  computed: {
    isMobile() {
      return this.$vuetify.breakpoint.name === 'xs' || this.$vuetify.breakpoint.name === 'sm';
    },
    isCustomDuration() {
      return this.poll.duration === 'custom';
    },
    canAddOption() {
      return this.options.length < this.MAX_OPTIONS;
    },
    checkPollOptionalOptions() {
      return this.options.slice(this.MIN_OPTIONS).every(option => !option.data || option.data.length <= this.MAX_LENGTH );
    },
    checkPollAllOptions() {
      return this.options && this.options.length !== 0 && this.options.slice(0, this.MIN_OPTIONS).every(option => option.data !== null && option.data !== '' && option.data.length <= this.MAX_LENGTH ) && this.checkPollOptionalOptions;
    },
    disableCreatePoll() {
      return !(Object.values(this.poll).length !== 0 && this.poll.question && this.poll.question.length <= this.MAX_LENGTH && this.checkPollAllOptions)
        || (this.isCustomDuration && !this.endDay);
    },
    questionPlaceholder() {
      return this.$t('composer.poll.create.drawer.field.question');
    },
    submitButton() {
      return this.$t(`composer.poll.create.drawer.action.${this.pollCreated ? 'update' : 'create'}`);
    },
    closeButton() {
      return this.$t('composer.poll.create.drawer.action.cancel');
    }
  },
  created() {
    document.addEventListener('exo-poll-open-drawer', this.openDrawer);
  },
  mounted() {
    document.querySelector('#vuetify-apps').appendChild(this.$el);
  },
  methods: {
    intializeDrawerFields() {
      // Created with its keys, so that the duration select and the votes visibility are reactive
      this.poll = {duration: '1week', votesVisible: false, multipleAnswers: false};
      this.endDay = null;
      this.options = [
        {
          id: 1,
          required: true,
          data: null
        },
        {
          id: 2,
          required: true,
          data: null
        }
      ];
      this.pollCreated = false;
    },
    openDrawer(event) {
      // The local day, as the date picker reads it: computed at each opening, a page can stay open overnight
      const now = new Date();
      this.today = this.$dateUtil.getISODate(now);
      // A month ahead, as the server allows (from the publication for a scheduled post, so never less):
      // the same day next month, or its last day when it is shorter (January 31 gives February 28)
      const lastDayOfNextMonth = new Date(now.getFullYear(), now.getMonth() + 2, 0).getDate();
      this.maxEndDay = this.$dateUtil.getISODate(new Date(now.getFullYear(), now.getMonth() + 1, Math.min(now.getDate(), lastDayOfNextMonth)));
      if (event) {
        this.activityToolbarAction = event?.detail?.activityToolbarAction;
      }
      if (!Object.values(this.savedPoll).length) {
        this.intializeDrawerFields();
      }
      else {
        this.options = JSON.parse(JSON.stringify(this.savedPoll.options));
        this.poll = JSON.parse(JSON.stringify(this.savedPoll));
        this.endDay = this.poll.endDay || null;
      }
      this.$nextTick().then(() =>  this.$refs.createPollDrawer.open());
    },
    closeDrawer() {
      this.$refs.createPollDrawer.close();
    },
    addOption() {
      // The id only keys the field in the list: it never leaves the drawer
      const nextId = Math.max(0, ...this.options.map(option => option.id)) + 1;
      this.options.push({
        id: nextId,
        required: false,
        data: null
      });
      // The add button may disappear (10th option): the keyboard focus goes to the new field
      this.$nextTick(() => {
        const fields = this.$el.querySelectorAll('.poll-option-field textarea');
        fields[fields.length - 1]?.focus();
      });
    },
    removeOption(index) {
      this.options.splice(index, 1);
      // The focused remove button is gone: the focus goes to the add button, always shown after a removal
      this.$nextTick(() => this.$el.querySelector('.poll-option-add')?.focus());
    },
    createPoll() {
      if (!this.disableCreatePoll) {
        if (!this.poll.duration) {
          this.poll.duration = document.getElementById('pollSelectedDuration').value;
        }
        this.poll.options = this.options;
        // A custom date ends the poll at the end of the chosen day, in the creator's timezone
        if (this.isCustomDuration) {
          const [year, month, day] = this.endDay.split('-').map(Number);
          this.poll.endDay = this.endDay;
          this.poll.endDateTime = new Date(year, month - 1, day, 23, 59, 59).getTime();
        } else {
          delete this.poll.endDay;
          delete this.poll.endDateTime;
        }
        this.pollCreated = true;
        if (this.activityToolbarAction) {
          document.dispatchEvent(new CustomEvent('create-poll-toolbar-action', {detail: {
            poll: this.poll
          }}));
          document.dispatchEvent(new CustomEvent('update-composer-poll-label', {detail: 'update'}));
        }
        this.$emit('poll-created', this.poll);
        this.closeDrawer();
      }
    },
  }
};
</script>
